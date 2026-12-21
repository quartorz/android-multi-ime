# android-skk

SKK 方式の Android 用日本語入力（IME）。

## インストール

1. [Releases](../../releases/latest) から APK をダウンロードしてインストールする。
2. アプリを開き、「キーボード設定を開く」から「SKK (android-skk)」を有効にする。

## 辞書

SKK 辞書は同梱していない。

## ビルド

`main` への push で GitHub Actions が署名付き APK をビルドする（ドキュメントのみの変更では実行しない）。`v*` 形式のタグを push するか、Actions の「Build APK」をバージョンを指定して手動実行すると、その APK を Releases に公開する。

署名には次の Secrets を使う。

- `KEYSTORE_BASE64`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`
