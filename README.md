# android-multi-ime

Android 用の多言語入力（IME）。物理キーボードでも画面キーボードでも使える。

- 日本語: SKK
- 中国語: 倉頡（第五代。設定で第三代に変更可）
- アラビア語: Arabic (101) 配列

## 操作

- Shift+Space / Ctrl+Space: 入力方式を切り替える
- Ctrl+J: 倉頡・アラビア語で英数入力と切り替える
- 候補の選択（SKK・倉頡共通）: スペースで次、`x` で前。5 個目からは一覧になり、`asdfjkl` で選択

## 画面キーボード

配列は JIS。アラビア語では Arabic (101) の文字を表示する。

- キーを上にフリック: Shift 付きで入力する
- Shift: 次の 1 打に付く。続けて 2 回タップすると固定
- Ctrl: 次の 1 打に付く
- かな/英数: Ctrl+J と同じ
- 方式: 入力方式を切り替える。長押しでほかの IME を選ぶ

数字や電話番号の欄ではテンキーを表示する。「記号」で通常の配列に切り替わる。

## インストール

1. [最新のビルド](../../releases/download/latest/android-multi-ime.apk)をダウンロードしてインストールする。
2. アプリを開き、「キーボード設定を開く」から「Multi IME」を有効にする。

## 辞書

SKK 辞書は同梱していない。アプリからダウンロードするか、ファイルを読み込む。

倉頡の表は [ibus-table-chinese](https://github.com/mike-fabian/ibus-table-chinese) のものを同梱している。

## 半角カナ

- 入力中の読みがないときに Ctrl+Q: 半角カナ入力に切り替える。もう一度 Ctrl+Q か、Ctrl+J でひらがなに戻る
- 変換中（▽・▼）に Ctrl+Q: 読みを半角カナで確定する

## Google による変換

設定で有効にすると、辞書に候補がないとき、読みを Google に送信して候補を取得する。既定では無効。

- Google Japanese Input
- Google Suggest（送り仮名のない語のみ）

URL・メールアドレスの欄と、プライベートモードでは送信しない。

## プライベートモード

Ctrl+Shift+J か、帯の左端のモード表示のタップで切り替わる。オンの間は🔒が付き、確定・登録した語をユーザー辞書に記録しない。

パスワードの欄と、アプリが学習を禁止している欄では自動でオンになる。

## ビルド

`master` への push で GitHub Actions が署名付き APK をビルドし、リリース `latest` を置き換える（ドキュメントのみの変更では実行しない）。`v*` 形式のタグを push するか、Actions の「Build APK」をバージョンを指定して手動実行すると、そのバージョンのリリースを作る。

バージョンコードはワークフローの実行番号。

署名には次の Secrets を使う。

- `KEYSTORE_BASE64`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`
