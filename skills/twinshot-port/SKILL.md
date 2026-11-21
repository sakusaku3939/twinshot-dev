---
name: twinshot-port
description: twinshotの比較結果を読み、AndroidとiOSで移植した画面の見た目の差を、移植先のコードを直して解消する。twinshot compareの指摘（report.json）を直すとき、移植した画面を元の画面に合わせるときに使う。
---

# twinshotで移植先の画面を直す

比較の1つ目の引数が基準（元の画面）、2つ目が検査対象（移植先）です。直すのは検査対象のコードです。

## 進め方

1. 両側のキャプチャテストを実行し、`twinshot compare <基準> <検査対象> --screen <画面>`で比べる。
2. 出力先の`report.json`で、画面ごとの`findings`と`notes`を読む。指摘ごとの画像`findings/<id>.png`で、該当箇所の基準と検査対象を見比べる。
3. 下の順番で、検査対象のコードを直す。
4. 検査対象のキャプチャを撮り直して比べ直し、`passed`がtrueになるまで繰り返す。

基準側のコード、キャプチャテストの対象、`twinshot.toml`の許容値は、比べる前提です。指摘を解消するときは、検査対象の見た目を基準に合わせます。

## 指摘の読み方

- 座標と大きさはdp/ptで、原点は画面の左上です。`(x, y) WxH`は枠の左上と大きさです。
- `report.json`の`base`と`target`は、それぞれの側での枠`[x, y, w, h]`です。
- `in Icon (Snacks.kt:121) in Row > IconButton`のようなコンポーネント名は、検査対象（なければ基準）のビュー階層から付きます。直す場所を探す手がかりにします。
- **`spacing`**：`the target has 3.7 dp less vertical space at y=0`は、y=0の位置で検査対象の縦の余白が3.7足りず、そこより下が全体に上へずれているという意味です。`shift`は検査対象から見た増減です。`drifts ... in steps under ...`は、項目ごとの小さな高さの差が積み重なっています。文字サイズや行の高さの端数、項目の余白を確かめます。
- **`pixels`**：`(#5456AC → #757DF5)`は基準の色→検査対象の色です。
  - `in the target it is offset by (dx, dy)`：同じものが検査対象では(dx, dy)だけずれて描かれている。
  - `the shape at ... WxH is drawn W'xH' at (x', y') in the target`：図形の大きさが違う。位置だけでなく、サイズの指定を確かめる。
- **`text_position`**、**`text_size`**：`(+dx, +dy)`、`+N wider`は検査対象から基準を引いた値です。
- **`text_content`**、**`text_lines`**：文字列と行数の違いです。行数が違うと下の要素もずれます。

## 直す順番

上の要素の余白がずれると、下の指摘が連鎖して出ます。根本の1件を直すと、残りがまとめて消えることがよくあります。

1. `canvas`（描画の大きさ）
2. `spacing`、`text_content`、`text_lines`、`text_missing`/`text_extra`
3. `text_position`、`text_size`、`text_color`、`control_*`
4. `pixels`

1件直すごとに比べ直し、残った指摘を読み直します。

## 文字の描画

- 検査対象の文字はすべて、アプリのフォント指定（Composeのテーマ、SwiftUIのフォントのmodifierなど）を通して描きます。システムフォントを直接指定した文字は、テスト用フォントに切り替わらず差になります。
- 文字サイズは整数にします。端数があると、行が下へ進むほどずれが積み重なります。

## 人に判断を返すもの

次の差は、基準に合わせて直すより、指摘のidと見立てを添えて人に報告します。

- 広い範囲にわたる、色の差がごく小さい差：グラデーションやぼかしの描画方法の違いであることが多い。
- 各OSの標準的な見た目に合わせた部品（戻るボタンの形など）：意図した差かどうかは人が決める。
- 末尾が省略記号で切れる文字の、切れる位置の違い。

承認（`twinshot approve`）は、人に指示されたときに実行します。`--finding <id>`で対象を絞り、`--reason`に理由を書きます。

## notesの扱い

`notes`は判定に影響しない記録です。次の2つは確かめます。

- `is not visible in the ... (covered); not compared`：覆われているとして比べなかった文字です。検査対象の画面で、本当に隠れるべき文字かを確かめます。
- `no glyphs stand out from the background`：背景との差が小さく、文字の見た目は比べていません（文字列は比べています）。

詳しい仕組みと指摘の種類は[比較の仕組み](../../docs/how-it-works.md)、コマンドと設定は[利用ガイド](../../docs/usage.md)を参照してください。
