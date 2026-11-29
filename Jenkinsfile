// Jenkins version of .github/workflows/ci.yml, same stages: secret-scan, build, installers, images, prerelease.
// Runs on the homelab Jenkins (jenkins.jmpz.de, only reachable over Tailscale) as a Multibranch Pipeline
// (GitHub Branch Source), so pull requests and main both build and report their status back to GitHub.
//
// GitHub webhooks cannot reach Jenkins through Tailscale, so main is polled (pollSCM below). For new branches and
// pull requests, set "Scan Multibranch Pipeline Triggers -> Periodically if not otherwise run" (e.g. 5 minutes)
// on the multibranch job.
//
// Agents:
//   linux   - JDK 25, Android SDK (ANDROID_HOME), Docker with buildx, curl, gh. Runs everything except the
//             Windows and macOS installers.
//   windows, macos - JDK 25 and Android SDK. Only used when listed in INSTALLER_PLATFORMS.
//
// Jenkins credentials (IDs):
//   github-token              Username with password: GitHub user + PAT (contents: write, packages: write).
//                             Pushes images to GHCR and creates the dev releases.
//   android-keystore          Secret file: the release keystore (.jks).
//   android-keystore-password Secret text.
//   android-key-alias         Secret text.
//   android-key-password      Secret text.
//
// Global environment variables (Manage Jenkins -> System -> Global properties), public values only,
// see .env.example: SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY, APP_API_URL. The Gradle build reads them directly.

// GitHub Actions already published dev builds up to dev-33; Jenkins build numbers start again at 1. The offset keeps
// APP_BUILD (Android versionCode, MSI version, dev-N tag) growing. Never lower it. MSI caps the build at 65535.
APP_BUILD_OFFSET = 100

pipeline {
  agent none

  options {
    disableConcurrentBuilds(abortPrevious: true)
    buildDiscarder(logRotator(numToKeepStr: '30', artifactNumToKeepStr: '10'))
    timestamps()
  }

  triggers {
    pollSCM('H/5 * * * *')
  }

  parameters {
    // Which installers to build. Add windows,macos once those agents exist.
    string(name: 'INSTALLER_PLATFORMS', defaultValue: 'linux', description: 'Comma separated: linux, windows, macos')
  }

  environment {
    // Build number for app versions: Android versionCode and the last part of the desktop version. Must only grow.
    APP_BUILD = "${env.BUILD_NUMBER.toInteger() + APP_BUILD_OFFSET}"
    GH_REPO = 'Frinshy/UniPlanner'
    IMAGE_PREFIX = 'ghcr.io/frinshy/tumplanner'
  }

  stages {
    stage('CI') {
      parallel {
        stage('secret-scan') {
          agent { label 'linux' }
          environment {
            GITLEAKS_VERSION = '8.30.1'
          }
          steps {
            sh '''
              curl -sSfL "https://github.com/gitleaks/gitleaks/releases/download/v${GITLEAKS_VERSION}/gitleaks_${GITLEAKS_VERSION}_linux_x64.tar.gz" \
                | tar -xz -C "$WORKSPACE_TMP" gitleaks
              "$WORKSPACE_TMP/gitleaks" git --redact --verbose .
            '''
          }
        }

        // ktlint + detekt + unit tests (JVM, wasm) + Android assemble, all via `build`; plus the release APK.
        stage('build') {
          agent { label 'linux' }
          steps {
            androidPackages()
            script {
              // Release signing key only outside pull requests; pull requests sign with the debug key.
              if (env.CHANGE_ID) {
                sh './gradlew build :androidApp:assembleRelease --console=plain'
              } else {
                withCredentials([
                  file(credentialsId: 'android-keystore', variable: 'ANDROID_KEYSTORE_PATH'),
                  string(credentialsId: 'android-keystore-password', variable: 'ANDROID_KEYSTORE_PASSWORD'),
                  string(credentialsId: 'android-key-alias', variable: 'ANDROID_KEY_ALIAS'),
                  string(credentialsId: 'android-key-password', variable: 'ANDROID_KEY_PASSWORD'),
                ]) {
                  sh './gradlew build :androidApp:assembleRelease --console=plain'
                }
              }
            }
            sh 'mv androidApp/build/outputs/apk/release/androidApp-release.apk "TumPlanner-${APP_BUILD}.apk"'
            archiveArtifacts artifacts: 'TumPlanner-*.apk', fingerprint: true
            stash name: 'android', includes: 'TumPlanner-*.apk'
          }
          post {
            always {
              junit testResults: '**/build/test-results/**/*.xml', allowEmptyResults: true
            }
            failure {
              archiveArtifacts artifacts: '**/build/reports/**', allowEmptyArchive: true
            }
          }
        }
      }
    }

    // Unsigned installers. Signing and notarization come in Phase 2 (PLAN.md).
    stage('installers') {
      matrix {
        axes {
          axis {
            name 'PLATFORM'
            values 'linux', 'windows', 'macos'
          }
        }
        when {
          beforeAgent true
          expression { params.INSTALLER_PLATFORMS.tokenize(', ').contains(PLATFORM) }
        }
        agent { label "${PLATFORM}" }
        stages {
          stage('package') {
            steps {
              androidPackages()
              script {
                if (isUnix()) {
                  sh './gradlew :composeApp:packageDistributionForCurrentOS --console=plain'
                } else {
                  bat 'gradlew.bat :composeApp:packageDistributionForCurrentOS --console=plain'
                }
              }
              dir('composeApp/build/compose/binaries/main') {
                archiveArtifacts artifacts: 'deb/*.deb, msi/*.msi, dmg/*.dmg', fingerprint: true
                stash name: "installer-${PLATFORM}", includes: 'deb/*.deb, msi/*.msi, dmg/*.dmg'
              }
            }
          }
        }
      }
    }

    // Every push to main: the server and web images for deploy/docker-compose.yml, on GHCR (amd64 and arm64).
    stage('images') {
      when {
        beforeAgent true
        branch 'main'
      }
      agent { label 'linux' }
      steps {
        androidPackages()
        sh '''
          ./gradlew :server:installDist :composeApp:wasmJsBrowserDistribution --console=plain
          rm -rf deploy/server/dist deploy/web/site
          cp -r server/build/install/server deploy/server/dist
          cp -r composeApp/build/dist/wasmJs/productionExecutable deploy/web/site
          chmod -R a+rX deploy/server/dist deploy/web/site
        '''
        withCredentials([usernamePassword(credentialsId: 'github-token', usernameVariable: 'GH_USER', passwordVariable: 'GH_TOKEN')]) {
          sh '''
            # QEMU for the arm64 build and a buildx builder that can build multi-platform images (both idempotent).
            docker run --privileged --rm tonistiigi/binfmt --install arm64 >/dev/null
            docker buildx inspect tumplanner >/dev/null 2>&1 || docker buildx create --name tumplanner --driver docker-container
            echo "$GH_TOKEN" | docker login ghcr.io -u "$GH_USER" --password-stdin
            for image in server web; do
              docker buildx build "deploy/$image" --builder tumplanner --platform linux/amd64,linux/arm64 --push \
                --label "org.opencontainers.image.source=https://github.com/${GH_REPO}" \
                --label "org.opencontainers.image.revision=${GIT_COMMIT}" \
                -t "$IMAGE_PREFIX-$image:latest" -t "$IMAGE_PREFIX-$image:dev-${APP_BUILD}"
            done
          '''
        }
      }
      post {
        always {
          sh 'docker logout ghcr.io || true'
        }
      }
    }

    // Every push to main: a prerelease with the APK and installers. Keeps the newest 10 dev builds.
    stage('prerelease') {
      when {
        beforeAgent true
        branch 'main'
      }
      agent { label 'linux' }
      options {
        skipDefaultCheckout()
      }
      steps {
        deleteDir()
        dir('dist') {
          unstash 'android'
          script {
            params.INSTALLER_PLATFORMS.tokenize(', ').each { unstash "installer-${it}" }
          }
        }
        withCredentials([usernamePassword(credentialsId: 'github-token', usernameVariable: 'GH_USER', passwordVariable: 'GH_TOKEN')]) {
          sh '''#!/usr/bin/env bash
            set -euo pipefail
            short_sha="${GIT_COMMIT::7}"
            # Installers keep their subfolders (dist/deb, dist/msi, dist/dmg), so pass every file, not the top level.
            mapfile -t files < <(find dist -type f)
            gh release create "dev-${APP_BUILD}" "${files[@]}" \
              --target "$GIT_COMMIT" \
              --prerelease \
              --title "Dev build ${APP_BUILD} (${short_sha})" \
              --notes "$(printf '%s\n' \
                "Automatic build of \\`main\\` at ${short_sha}." \
                "" \
                "- Android: \\`TumPlanner-${APP_BUILD}.apk\\` (versionCode ${APP_BUILD})" \
                "- Linux: \\`.deb\\`, Windows: \\`.msi\\`, macOS: \\`.dmg\\` (version 1.0.${APP_BUILD}, unsigned)")"

            # Delete old dev builds.
            gh release list --limit 100 --json tagName,isPrerelease --jq '.[] | select(.isPrerelease) | .tagName' \
              | grep '^dev-' | sort -t- -k2 -n -r | tail -n +11 \
              | xargs -r -I{} gh release delete {} --yes --cleanup-tag
          '''
        }
      }
    }
  }
}

// Installs the SDK packages the Gradle build needs (what android-actions/setup-android did). No-op when present.
def androidPackages() {
  if (isUnix()) {
    sh 'yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --install "platform-tools" "platforms;android-37.1" >/dev/null'
  } else {
    bat 'echo y| "%ANDROID_HOME%\\cmdline-tools\\latest\\bin\\sdkmanager.bat" --install "platform-tools" "platforms;android-37.1" >nul'
  }
}
