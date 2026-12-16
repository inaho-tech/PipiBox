# PixBox

pixivFANBOXの投稿を読み、気になる作品を端末で整理できる非公式Androidクライアントです。

[ダウンロード](https://github.com/inaho-tech/pixbox/releases/latest) · [リリース一覧](https://github.com/inaho-tech/pixbox/releases) · [不具合報告](https://github.com/inaho-tech/pixbox/issues)

## PixBoxについて

- **読む** — 新着・支援中・お気に入りをホームで切り替え、クリエイターや投稿を探せます。画像は全画面で表示でき、本文内検索にも対応しています。
- **整理する** — 「あとで読む」、コレクション、閲覧履歴を端末に保存します。閲覧可能な投稿はPDFや画像ZIPとして保存できます。
- **見た目を変える** — ライト、ダーク、ブラック、壁紙配色、5色のアクセントカラーを選べます。対応端末ではガラス風ナビゲーションを使えます。
- **ログインする** — ゲストで公開投稿を読めます。支援中の投稿やアカウント機能は、pixivFANBOXの公式ログイン画面からログインすると使えます。

## インストールと更新

Android 8.0（API 26）以降に対応しています。[GitHub Releases](https://github.com/inaho-tech/pixbox/releases)で公開されている署名済みAPKをインストールしてください。

PixBoxは起動時にGitHub Releasesの更新を確認します。**設定 → アップデート**で変更内容を読んで、APKをダウンロードできます。インストールはAndroidの確認画面で確定します。初回は端末の設定で、PixBoxからのインストールを許可する必要があります。

## データの扱い

ライブラリと履歴は端末内で管理し、ゲストとFANBOXアカウントごとに分けています。FANBOXのログイン画面はpixivの公式ページを使い、保存したセッション情報はAndroid Keystoreで管理した鍵で暗号化します。アプリの起動や復帰にPINを設定できます。

PixBoxは、閲覧に必要なpixivFANBOXや埋め込み元サイトと、更新に必要なGitHubへ通信します。更新確認にFANBOXのログイン情報は使いません。

## ビルド

AGP 9.5.3に対応するAndroid Studio、JDK 21、Android SDK 37.2を用意してください。

```powershell
.\gradlew.bat :fanbox-api:test :app:testDebugUnitTest :app:assembleRelease
```

macOSやLinuxでは `./gradlew` を使います。未署名のAPKは `app/build/outputs/apk/release/app-release-unsigned.apk` に出力されます。

### リリースの準備

1. `versionName` と `versionCode` を更新し、配布先と同じ署名鍵でリリースAPKに署名します。
2. GitHub Releasesで `vX.Y.Z` のタグを使い、署名したAPKを `PixBox-X.Y.Z.apk` として添付します。
3. 公開した安定版リリースをアプリが取得します。インストール前に、アプリID、バージョン、署名と、公開されていればSHA-256を検証します。

## プロジェクト構成

| ディレクトリ | 内容 |
| --- | --- |
| `app/` | Androidアプリ。Jetpack Composeによる画面、ライブラリ、ログイン、アップデーター |
| `fanbox-api/` | FANBOXの通信、投稿やクリエイターのデータ変換 |
| `gradle/` | Gradle Wrapperとライブラリのバージョン設定 |

## ライセンス

[Apache License 2.0](LICENSE)。同梱コンポーネントの必須表記は [NOTICE](NOTICE) と [ライセンス原文](app/src/main/assets/licenses/) にあり、アプリ内の **マイページ → ライセンス** でも確認できます。
