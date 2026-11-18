# 取得形式（`twinshot/capture@4`）

1つの取得結果は、`capture.json` と、そこに書かれたスクリーンショットを入れたディレクトリで、1画面の描画を表します。この形式を書き出せるものなら何でも `twinshot compare` の入力にできます。`android/capture`（Compose）と `TwinshotCapture` Swift パッケージ（SwiftUI）は、その書き出し側の2つの実装です。複数の画面をまとめるディレクトリには、画面ごとに1つのサブディレクトリを置き、両プラットフォームで同じ名前にします。

```json
{
  "schema": "twinshot/capture@4",
  "platform": "android",
  "scale": 3.0,
  "size": [402, 874],
  "screenshot": "screenshot.png",
  "elements": [
    {"kind": "text", "frame": [16, 16, 91.7, 38.3], "text": "Profile"},
    {"kind": "switch", "frame": [318, 409.7, 52, 32]}
  ]
}
```

| 項目 | 意味 |
|---|---|
| `scale` | 論理単位（dp / pt）あたりのスクリーンショットの画素数。 |
| `size` | 論理単位での描画の大きさ。 |
| `elements` | 文字の枠と標準部品。順序は問いません。 |
| `components` | 省略可。アプリの composable または SwiftUI のビュー：`name`、`source`（`File.kt:line`。iOS では空）、`frame`、`path`（その部品を含むアプリの composable）。指摘に名前を付けるためだけに使います。 |

要素の項目：

| 項目 | 意味 |
|---|---|
| `kind` | `text`、または標準部品の `switch`、`checkbox`、`radio`、`slider`、`progress`、`picker`、`textfield`。 |
| `frame` | 論理単位での `[x, y, 幅, 高さ]`。 |
| `text` | `kind: text` では必須の文字列。範囲を位置で対応付けたあと、完全一致で比べます。 |

バージョン4では、両プラットフォームとも文字の枠と文字列が必須です。古い取得結果は描画し直す必要があります。変換や互換のモードはありません。

それ以外の画面上のもの（カード、画像、区切り線、背景）は画素として比べるので、項目は不要です。
