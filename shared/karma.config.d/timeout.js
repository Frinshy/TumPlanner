// The sync simulation runs thousands of seeded runs; Mocha's default timeout is 2 s.
config.set({ client: { mocha: { timeout: 180000 } }, browserNoActivityTimeout: 180000 });
