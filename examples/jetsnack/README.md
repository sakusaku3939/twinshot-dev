# Jetsnack

[Jetsnack](https://github.com/android/compose-samples/tree/main/Jetsnack)の商品詳細画面とカート画面を、SwiftUIへ移植した版と比べるサンプルです。

```sh
./run.sh
```

`run.sh`は[android/compose-samples](https://github.com/android/compose-samples)を`compose-samples/`にクローンし、固定のコミットに変更を適用してから両方の画面を描画して比べます。商品詳細画面では戻るボタンの大きさなどが差分として検出されます。カート画面では、AndroidがMaterial 3の標準コンポーネントである`TopAppBar`を使い、iOSの移植版が同じ見た目のバーを自前で描いているため、`navbar`がAndroidにしかない差分が1件出ます。

- **`android/jetsnack.patch`**：Jetsnackへの変更。比べるプレビューの画面名（`@Twinshot("cart")`、`@Twinshot("detail")`）、Robolectricで描画する設定
- **`android/PreviewCaptureTest.kt`**：Androidのキャプチャテスト
- **`ios/`**：SwiftUIの移植版（同じ画面名を付けたプレビュー付き）とキャプチャテスト

## ライセンス

JetsnackはThe Android Open Source Projectによるもので、Apache License 2.0で公開されています。

- `android/jetsnack.patch`で変更したファイルには、変更箇所に`Changed for twinshot`と記しています。
- `ios/JetsnackPort/`の移植版はJetsnackの派生物で、Apache License 2.0に従います。Jetsnackから移植したファイルには、元の著作権表示を記しています。
- Jetsnackのフォント（SIL Open Font License）は使いません。比べるときはテスト用フォントに置き換えます。
- このサンプルは、GoogleやThe Android Open Source Projectが提供または推奨するものではありません。
