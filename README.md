# android-multi-ime

物理キーボードで使う Android 用の多言語入力（IME）。

- 日本語: SKK
- 中国語: 倉頡（第五代。設定で第三代に変更可）
- アラビア語: Arabic (101) 配列

## 操作

- Shift+Space / Ctrl+Space: 入力方式を切り替える
- Ctrl+J: 倉頡・アラビア語で英数入力と切り替える
- 倉頡: スペースで変換、1〜9 で候補を選択、`-` と `=` でページ移動

## インストール

1. [最新のビルド](../../releases/download/latest/android-multi-ime.apk)をダウンロードしてインストールする。
2. アプリを開き、「キーボード設定を開く」から「Multi IME」を有効にする。

## 辞書

SKK 辞書は同梱していない。アプリからダウンロードするか、ファイルを読み込む。

倉頡の表は [ibus-table-chinese](https://github.com/mike-fabian/ibus-table-chinese) のものを同梱している。

## ビルド

`master` への push で GitHub Actions が署名付き APK をビルドし、リリース `latest` を置き換える（ドキュメントのみの変更では実行しない）。`v*` 形式のタグを push するか、Actions の「Build APK」をバージョンを指定して手動実行すると、そのバージョンのリリースを作る。

バージョンコードはワークフローの実行番号。

署名には次の Secrets を使う。

- `KEYSTORE_BASE64`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`
