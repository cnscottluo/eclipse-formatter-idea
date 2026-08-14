# Marketplace release guide

Releases are published to the JetBrains Marketplace default channel when a `v*` tag is pushed. For example, tag `v1.0.0` publishes plugin version `1.0.0`.

## Generate signing material

Run these commands on a trusted machine. The `.signing` directory is ignored by Git.

```bash
mkdir -p .signing
openssl genpkey \
  -algorithm RSA \
  -aes-256-cbc \
  -out .signing/private.pem \
  -pkeyopt rsa_keygen_bits:4096
openssl req \
  -new \
  -x509 \
  -sha256 \
  -days 3650 \
  -key .signing/private.pem \
  -out .signing/certificate-chain.pem \
  -subj "/CN=Scott Luo"
```

Store the private-key password in a password manager. Do not commit the `.signing` directory or paste signing material into issues, logs, or chat messages.

## Configure GitHub Secrets

Add these repository secrets under **Settings → Secrets and variables → Actions**:

| Secret | Value |
| --- | --- |
| `PUBLISH_TOKEN` | JetBrains Marketplace Permanent Token |
| `CERTIFICATE_CHAIN` | Complete contents of `.signing/certificate-chain.pem` |
| `PRIVATE_KEY` | Complete contents of `.signing/private.pem` |
| `PRIVATE_KEY_PASSWORD` | Password used when generating the private key |

## Publish a release

Verify the configured signing material locally before publishing:

```bash
./sign.sh
```

1. Update `pluginVersion` in `gradle.properties`.
2. Add the release to `CHANGELOG.md` using the same version.
3. Run the local verification commands.
4. Commit and push the release changes.
5. Create and push the matching tag.

```bash
./gradlew clean test verifyPluginStructure buildPlugin verifyPlugin
git tag v1.0.0
git push origin v1.0.0
```

The release workflow verifies that the tag and `pluginVersion` match before signing and publishing the plugin.
It also creates a GitHub release containing the signed plugin ZIP.

Before the first release, capture the images listed in `docs/marketplace-listing.md` from the final release build and upload them to the Marketplace listing.
