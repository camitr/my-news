# Anews

An Android news app: the top 10 tech stories, top 5 from India, top 5 from the world and
top 5 in science on one page, plus a tab for each category (also Business, Sport, Health and
Entertainment). The Tech tab can switch to
Hacker News, which then also fills the tech top 10. Stories open in the browser. The last loaded stories stay readable offline.

News comes straight from publishers' public RSS feeds, so there is no account, API key or server.
Feeds and the number of stories per section are listed at the top of `News.kt`.
Check each publisher's feed terms before distributing the app.

## Build and test

    export JAVA_HOME=~/dev/jdk17
    ./gradlew assembleRelease testDebugUnitTest

The APK is written to `app/build/outputs/apk/release/app-release.apk`.

## Run on a phone over Wi-Fi

Turn on Developer options > Wireless debugging on the phone (Android 11 or later), run
`scripts/dev-phone.sh pair` once, then `scripts/dev-phone.sh`.

## Versions

The app follows [Semantic Versioning](https://semver.org). The number lives in `version.txt`.
Add notes under "Unreleased" in `CHANGELOG.md` as you work and commit them, then run
`scripts/release.sh patch` (fixes), `minor` (new features) or `major` (big changes).
It runs the tests, commits, and tags the release, for example `v1.1.0`.
