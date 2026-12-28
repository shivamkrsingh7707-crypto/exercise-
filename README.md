# Nqubix Fit (Phase 1)
## Upload from Termux
1. Create an empty GitHub repo.
2. Run `termux-setup-storage`, then `pkg install git unzip`
3. `mkdir ~/fit && cd ~/fit && unzip ~/storage/downloads/NqubixFit-phase1.zip`
4. `git init -b main && git add . && git commit -m "Phase 1"`
5. `git remote add origin https://github.com/YOUR_NAME/YOUR_REPO.git && git push -u origin main`
   (use a personal access token with repo and workflow scopes as the password)

## Install
GitHub > Actions > latest run > Artifacts > NqubixFit-apk. Unzip it, open the APK, allow installs from that app.

The signing key in app/test.p12 is for testing only. Never publish with it.
