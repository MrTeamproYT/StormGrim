# StormGrim versioning

- `baseVersion` in `version.properties` is the current release line version.
- `updateCount` counts feature/update deliveries within the same release line.
- Every 3 updates -> bump release version (new `baseVersion`), reset `updateCount=0`, `bfCount=0`.
- If delivery is only a fix (no feature/change set) -> do not bump updateCount; increment `bfCount` and publish as `baseVersion-BF<bfCount>`.
- Build reads `version.properties` (source of truth) instead of hardcoded version in `build.gradle.kts`.

Examples:
- 2.3.75, updateCount=1 -> 2.3.75
- 2.3.75, updateCount=3 -> bump to 2.3.76, reset counters
- 2.3.75 fix only, bfCount=1 -> 2.3.75-BF1
