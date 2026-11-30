# キャプチャ形式（`twinshot/capture@5`）

1画面のキャプチャは、`capture.json`と、そこで指定したスクリーンショットを含むディレクトリです。
複数の画面を比較するときは、画面ごとにサブディレクトリを作り、両プラットフォームで名前をそろえます。

`twinshot compare`は、この形式のキャプチャを入力として受け取ります。
`android/capture`（Compose）と`TwinshotCapture` Swiftパッケージ（SwiftUI）で書き出せます。

`twinshot compare`が読むのは`twinshot/capture@5`だけです。ほかの版（`capture@4`など）のキャプチャは、版が違うことを示すエラーになります。twinshotを更新したら、同じ版のキャプチャのライブラリで両側を撮り直してください。

```json
{
  "schema": "twinshot/capture@5",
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
| `elements` | 文字の枠とOS標準のUIコンポーネント。順序は問いません。 |
| `components` | 省略可。アプリのcomposableまたはSwiftUIのビュー：`name`、`source`（`File.kt:line`。iOSでは空）、`frame`、`path`（そのコンポーネントを含むアプリのcomposable）。差分に名前を付けるためだけに使います。 |
| `notes` | 省略可。キャプチャについての注記：`kind`と`message`（下記）。`twinshot compare`は、どちらの側かを`message`の前に添えて（`in the target: …`）レポートの`notes`に写します。 |

## 注記の項目

注記は、キャプチャとレポートで同じ形です。

| 項目 | 意味 |
|---|---|
| `kind` | `unchecked`：比べなかった範囲（iOSのプレビューが表示したシートの中身など、キャプチャに写らないもの）。この注記がある画面は、承認するまで合格にしません。`info`：判定に関係しない記録。 |
| `message` | 注記の内容。 |

## 要素の項目

| 項目 | 意味 |
|---|---|
| `kind` | `text`、またはOS標準のUIコンポーネントの`switch`、`checkbox`、`radio`、`slider`、`progress`、`picker`、`textfield`、`navbar`、`tabbar`、`toolbar`、`tabs`、`pagecontrol`。 |
| `frame` | 論理単位での`[x, y, 幅, 高さ]`。 |
| `text` | `kind: text`の空でない文字列。範囲を位置で対応付けたあと、完全一致で比べます。空の文字列のテキストは何も描かないので、要素にしません。実行した時刻で表示が変わる文字（iOSの`Text(date, style: .timer)`、`.relative`、`.offset`、`Text(timerInterval:)`）では省略します。その範囲は文字列を比べずに、比べなかった範囲の注記（`kind: unchecked`）をレポートの`notes`に書き、位置、大きさ、色、行数は比べます。その画面は、注記を承認するまで合格にしません。 |

それ以外の画面上のもの（カード、画像、区切り線、背景）は画素として比べるので、項目は不要です。
