# Security policy

## Official Minecraft artifacts

Worldline never redistributes official Beta 1.7.3 client or dedicated-server JARs, original assets, or decompiled game sources. Hash-frozen oracles are acquired locally. Public GitHub-hosted workflows must not run `tools/artifacts/Acquire.java client` or copy `minecraft-b1.7.3-client.jar`.

## Reporting a vulnerability

Email the maintainer through the GitHub account that owns this repository. Do not open a public issue for undisclosed oracle, credential, or supply-chain defects.

## Supply chain

- `tokei` is pinned by version in `quality/tokei-pins.properties`.
- JDK pins are a closed set in `quality/jdk-pins.properties`.
- Every third-party component, its license and how it is fetched is listed in `THIRD_PARTY_NOTICES.md`.
- The only workflow, `.github/workflows/gate.yml`, runs the static gate and never downloads game JARs.

## Branch protection

Enabling GitHub `main` branch protection is an operator action (repository administration). This tree cannot turn it on. Verify live protection with:

```text
gh api repos/lucasrgt/Worldline/branches/main/protection
```

A local markdown note is not proof that protection is enabled.
