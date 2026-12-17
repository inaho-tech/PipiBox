<p align="center">
  <img src="assets/pipibox-icon.svg" width="88" alt="PipiBoxのアイコン">
</p>
<h1 align="center">PipiBox</h1>
<p align="center">
  <strong>支援中のクリエイターを追い、読みたい投稿を手元に。</strong><br>
  pixivFANBOXの投稿を閲覧・整理する非公式Androidクライアントです。
</p>
<p align="center">日本語 · <a href="README.en.md">English</a></p>
<p align="center">
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&amp;logoColor=white" alt="Android 8.0以上">
  <img src="https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&amp;logoColor=white" alt="KotlinとCompose">
  <img src="https://img.shields.io/badge/Library-On--device-FF9F0A" alt="端末内ライブラリ">
  <img src="https://img.shields.io/badge/License-Apache--2.0-202124" alt="Apache License 2.0">
</p>
<p align="center">
  <a href="https://github.com/inaho-tech/PipiBox/releases"><img src="https://img.shields.io/badge/Get_it_on-GitHub_Releases-24292f?style=for-the-badge&amp;logo=github" alt="GitHub Releasesから入手"></a>
</p>

## スクリーンショット

ダークモードでサンプルデータを表示した画面です。

<table>
  <tr>
    <td align="center"><img src="screen-shot/home-tab.png" width="240" alt="PipiBoxのホーム"><br><sub>ホーム</sub></td>
    <td align="center"><img src="screen-shot/search-tab.png" width="240" alt="PipiBoxの探す"><br><sub>探す</sub></td>
    <td align="center"><img src="screen-shot/creator-tab.png" width="240" alt="PipiBoxのクリエイター"><br><sub>クリエイター</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="screen-shot/creator-page.png" width="240" alt="PipiBoxのクリエイターページ"><br><sub>クリエイターページ</sub></td>
    <td align="center"><img src="screen-shot/post.png" width="240" alt="PipiBoxの投稿詳細"><br><sub>投稿詳細</sub></td>
    <td align="center"><img src="screen-shot/library-tab.png" width="240" alt="PipiBoxのライブラリ"><br><sub>ライブラリ</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="screen-shot/mypage-tab.png" width="240" alt="PipiBoxのマイページ"><br><sub>マイページ</sub></td>
  </tr>
</table>

## PipiBoxについて

クリエイターの検索、投稿の閲覧、端末内ライブラリを一つのアプリで使えます。ゲストでも公開投稿を読めます。pixivFANBOXの公式画面でログインすると、支援中の投稿やアカウント機能を利用できます。

## プライバシー

- ライブラリと閲覧履歴は端末内で管理し、アカウントごとに分けて保存します。
- ログインはpixivFANBOXの公式画面で行い、保存したセッション情報はAndroid Keystoreで管理する鍵で暗号化します。
- 起動時やアプリに戻ったときに、6桁のPINでロックできます。

投稿の表示にはpixivFANBOXや埋め込み元のサービスと、更新確認にはGitHub Releasesと通信します。更新確認にFANBOXのログイン情報は使用しません。

## 機能

### ホームと検索

- ログイン後はホームで「新着」と「支援中」を左右のスワイプで切り替え。
- クリエイター一覧では支援中・フォロー中・最近閲覧・ミュートを切り替え。ゲストはホームから公開投稿を探せます。
- クリエイター名やIDで検索。FANBOXのURLから投稿やプロフィールを表示。

### 閲覧とアプリ内ブラウザ

- 投稿の本文内検索、リンクカード、全画面の画像ビューア。
- 支援プラン、おたより、ヘルプをアプリ内で表示。

### ライブラリと保存

- 「あとで読む」、コレクション、読みかけの投稿の再開。
- 対応する投稿をPDFや画像ZIPとして保存。

### 設定と操作

- テーマ、壁紙配色、5色のアクセントカラー。
- フォーカスモードでAndroidのステータスバーとナビゲーションバーを非表示。画面端からスワイプすると一時的に表示できます。
- GitHub Releasesから更新の確認とダウンロード。

## プロジェクト構成

~~~text
.
├── app/          Androidアプリ（Kotlin / Jetpack Compose）
├── assets/       README用の素材
├── screen-shot/  アプリのスクリーンショット
├── fanbox-api/   FANBOXとの通信とレスポンスの解析
└── gradle/       Gradleの設定とWrapper
~~~

## ビルド

必要なもの

- AGP 9.5.3に対応するAndroid Studio
- JDK 21
- Android SDK 37.2

~~~powershell
.\gradlew.bat :fanbox-api:test :app:testDebugUnitTest :app:assembleRelease
~~~

macOSやLinuxでは `./gradlew` を使います。未署名のAPKは `app/build/outputs/apk/release/app-release-unsigned.apk` に出力されます。

## アップデート

PipiBoxは起動時に[GitHub Releases](https://github.com/inaho-tech/PipiBox/releases)を確認し、新しいバージョンがあれば変更内容を表示します。「更新する」を選ぶとAPKをダウンロードし、アプリID、バージョン、署名、公開されている場合はSHA-256も検証してから、Androidのインストール画面を開きます。初回はPipiBoxからのインストールを端末で許可してください。

「あとで」を選んだ場合は、**マイページ → 設定 → アップデート**から更新できます。モックモードでは更新を確認しません。

新規インストールには `PipiBox-X.Y.Z.apk` を選んでください。v0.3.37 以降はリポジトリIDで最新版を確認し、改名前後の配布URLに対応します。旧版で更新が見つからない場合は、上の配布リンクからAPKをダウンロードして上書きインストールしてください。

配布時はバージョン名とコードを更新し、`vX.Y.Z` のリリースに、インストール済みのアプリと同じ鍵で署名した `PipiBox-X.Y.Z.apk` を添付します。

## 利用にあたって

保存の権限があるコンテンツだけを保存し、各サービスの利用規約に従ってください。

## ライセンス

[Apache License 2.0](LICENSE)。同梱コンポーネントの必須表記は [NOTICE](NOTICE)、[ライセンス原文](app/src/main/assets/licenses/)、アプリ内のライセンス画面で確認できます。

## 作者

[Inaho Tech](https://github.com/inaho-tech)
