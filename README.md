# Persistent APK signing and updates

## Keep the same signing identity
Android only accepts an in-place update when the new APK is signed with the same private signing key as the installed APK. Never generate a new key for later releases and never commit the keystore or passwords to this repository.

Configure these GitHub Actions repository secrets in **Settings → Secrets and variables → Actions**:

- `PARTY_X_KEYSTORE_BASE64`: base64-encoded contents of the one permanent JKS/PKCS12 keystore
- `PARTY_X_KEYSTORE_PASSWORD`
- `PARTY_X_KEY_ALIAS`
- `PARTY_X_KEY_PASSWORD`

Use the exact same keystore and values in BOTH PARTY-X and PARTY-X-SERVER repositories. Keep an offline backup of the keystore in a safe place. If it is lost, future updates cannot preserve the installed app identity.

After secrets are configured, pushes and manual workflow runs produce a signed release APK inside a ZIP artifact. Before each release, increase `versionCode` and update `versionName` in `app/build.gradle.kts`.

If signing secrets are absent, the workflow deliberately builds a debug APK and labels it as an initial/test build. Debug APKs are not suitable for updating a signed release installation.

## Publishing updates from PARTY X SERVER
The server app is being prepared to publish a version manifest and APK from the phone-hosted server. A public/reachable server address (or a tunnel when the mobile operator blocks inbound connections) is still required for players outside the same local network. Android requires the player to approve installation; apps cannot silently replace themselves.
