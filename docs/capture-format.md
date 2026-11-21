# キャプチャ形式（`twinshot/capture@4`）

1つのキャプチャは、`capture.json`と、そこに書かれたスクリーンショットを入れたディレクトリで、1画面の描画を表します。この形式を書き出せるものなら何でも`twinshot compare`の入力にできます。`android/capture`（Compose）と`TwinshotCapture` Swiftパッケージ（SwiftUI）は、その書き出し側の2つの実装です。複数の画面をまとめるディレクトリには、画面ごとに1つのサブディレクトリを置き、両プラットフォームで同じ名前にします。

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
| `elements` | 文字の枠とOS標準のコントロール。順序は問いません。 |
| `components` | 省略可。アプリのcomposableまたはSwiftUIのビュー：`name`、`source`（`File.kt:line`。iOSでは空）、`frame`、`path`（そのコンポーネントを含むアプリのcomposable）。指摘に名前を付けるためだけに使います。 |

要素の項目：

| 項目 | 意味 |
|---|---|
| `kind` | `text`、またはOS標準のコントロールの`switch`、`checkbox`、`radio`、`slider`、`progress`、`picker`、`textfield`。 |
| `frame` | 論理単位での`[x, y, 幅, 高さ]`。 |
| `text` | `kind: text`では必須の文字列。範囲を位置で対応付けたあと、完全一致で比べます。 |

それ以外の画面上のもの（カード、画像、区切り線、背景）は画素として比べるので、項目は不要です。
