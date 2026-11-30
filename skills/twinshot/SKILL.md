---
name: twinshot
description: twinshotの比較結果を読み、AndroidとiOSで移植した画面の見た目の差を、移植先のコードを直して解消する。twinshot compareの差分（report.json）を直すとき、移植した画面を元の画面に合わせるときに使う。
---

# twinshot

比較の1つ目の引数が基準（元の画面）、2つ目が比較対象（移植先）です。直すのは比較対象のコードです。

## 進め方

1. 両側のキャプチャテストを実行し、`twinshot compare <基準> <比較対象> --screen <画面>`で比べる。
2. 出力先の`report.json`で、画面ごとの`status`、`findings`、`notes`を読む。差分ごとの画像`findings/<id>.png`で、該当箇所の基準と比較対象を見比べる。
3. 下の順番で、比較対象のコードを直す。
4. 比較対象のキャプチャを撮り直して比べ直し、`status`が`pass`になるまで繰り返す。`unverified`は合格ではありません（[notesの扱い](#notesの扱い)）。

基準側のコード、キャプチャテストの対象、`twinshot.toml`の許容値は、比べる前提です。差分を解消するときは、比較対象の見た目を基準に合わせます。

画面は、両OSのプレビューに付けた画面名（Android`@Twinshot("<画面>")`、iOS`.twinshot("<画面>")`）で対応付きます。移植先に画面を作るときは、移植元と同じ画面名を付けたプレビューを作ります。

iOSでは、プレビューが`.sheet`（`presentationDetents`付きを含む）や`.fullScreenCover`で表示した中身はキャプチャに写りません。シートの中身を比べる画面は、`.sheet`で包まず、中身のビュー（例：`NotificationHelpSheet()`）を直接プレビューに書きます。

## 差分の読み方

- 座標と大きさはdp/ptで、原点は画面の左上です。`(x, y) WxH`は枠の左上と大きさです。
- `report.json`の`base`と`target`は、それぞれの側での枠`[x, y, w, h]`です。
- `in Icon (Snacks.kt:121) in Row > IconButton`のようなコンポーネント名は、比較対象（なければ基準）のビュー階層から付きます。直す場所を探す手がかりにします。
- **`spacing`**：`the target has 3.7 dp less vertical space at y=0`は、y=0の位置で比較対象の縦の余白が3.7足りず、そこより下が全体に上へずれているという意味です。`shift`は比較対象から見た増減です。`drifts ... in steps under ...`は、項目ごとの小さな高さの差が積み重なっています。文字サイズや行の高さの端数、項目の余白を確かめます。
- **`pixels`**：`(#5456AC → #757DF5)`は基準の色→比較対象の色です。
  - `in the target it is offset by (dx, dy)`：同じものが比較対象では(dx, dy)だけずれて描かれている。
  - `the shape at ... WxH is drawn W'xH' at (x', y') in the target`：図形の大きさが違う。位置だけでなく、サイズの指定を確かめる。
- **`text_position`**、**`text_size`**：`(+dx, +dy)`、`+N wider`は比較対象から基準を引いた値です。
- **`text_content`**、**`text_lines`**：文字列と行数の違いです。行数が違うと下の要素もずれます。

## 直す順番

上の要素の余白がずれると、下の差分が連鎖して出ます。根本の1件を直すと、残りがまとめて消えることがよくあります。

1. `canvas`（描画の大きさ）
2. `spacing`、`text_content`、`text_lines`、`text_missing`/`text_extra`
3. `text_position`、`text_size`、`text_color`、`control_*`
4. `pixels`

1件直すごとに比べ直し、残った差分を読み直します。

## 文字の描画

- 両OSとも、すべてのフォント指定がテスト用フォントに置き換わります。
- 描かれる文字にテスト用フォントにない文字があると、キャプチャテストはその画面でエラーになります（`has no glyph for: "設" (U+8A2D) ... in text "..." at (x, y)`）。日本語なら、エラーの指示どおり`fonts/make_test_fonts.py --japanese`で作った`fonts/japanese`をフォントのディレクトリ（Android`twinshot.fonts`、iOS`TWINSHOT_FONTS`）に指定して撮り直します。絵文字など、どのテスト用フォントにもない文字は、人に報告します。
- 文字サイズは整数にします。端数があると、行が下へ進むほどずれが積み重なります。

## 人に判断を返すもの

次の差は、基準に合わせて直すより、差分のidと見立てを添えて人に報告します。

- 広い範囲にわたる、色の差がごく小さい差分：グラデーションやぼかしの描画方法の違いであることが多い。
- 各OSの標準的な見た目に合わせた部品（戻るボタンの形など）：意図した差分かどうかは人が決める。
- 末尾が省略記号で切れる文字の、切れる位置の違い。

承認（`twinshot approve`）は、人に指示されたときに実行します。`--finding <id>`で対象を絞り、`--reason`に理由を書きます。

## notesの扱い

注記の`kind`は2種類です。

- `unchecked`：比べなかった範囲です。差分がなくても、画面の`status`は`unverified`になり、合格ではありません。比べられる形に直すか、人に報告します。自分で承認してはいけません。承認は、人がその範囲を確かめたときに、人の指示で行います。
- `info`：判定に影響しない記録です。

`unchecked`の注記：

- `in the target: the preview presents a sheet; presented content is not captured`：比較対象のプレビューがシートを表示しており、その中身は写っていません。比較対象が空の画面として差分が出るのはこのためです。差分を直す前に、プレビューをシートの中身を直接描く形に書き換えます。`in the base:`で出たときは、基準側のプレビューの問題として人に報告します。
- `changes with time and has no fixed string; wording not checked`：iOSの`Text(date, style: .timer)`などの、実行した時刻で表示が変わる文字です。文字列は比べていません（位置、大きさ、色、行数は比べています）。表示する文字列が基準と同じになっているかをコードで確かめ、人に報告します。

`info`の注記のうち、次の2つは確かめます。

- `is not visible in the ... (covered); not compared`：覆われているとして比べなかった文字です。比較対象の画面で、本当に隠れるべき文字かを確かめます。
- `no glyphs stand out from the background`：背景との差が小さく、文字の見た目は比べていません（文字列は比べています）。

詳しい仕組みと差分の種類は[比較の仕組み](../../docs/how-it-works.md)、コマンドと設定は[利用ガイド](../../docs/usage.md)を参照してください。
