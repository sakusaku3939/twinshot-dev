# twinshot

Android と iOS で同じ画面を作ったとき、移植先が同じ見た目になっているかを確かめるツールです。

両方の画面を同じテスト用フォントで描画し、画素で比べます。文字の字形と OS 標準の部品（スイッチなど）はプラットフォームごとに違って当然なので、比較から外して別に検査します。要素に ID を付ける必要はありません。

![Android を基準に、3か所の差を入れた iOS と、異なる画素を並べた例](docs/demo-report.png)

```
$ twinshot compare captures/android captures/ios
FAIL profile: 9 finding(s), 91% pixel-compared (text 8%, controls 1%)
  [pixels] area at (32, 165) 338x44 in ProfileScreen differs over 13446 dp² (#5B6CFF → #6C63FF)
  [text_position] text at (55, 251) 39x29 in ProfileScreen is offset by (+1.3, +0.0)
  ...
```

> 試作段階です。

## できること

- レイアウト、余白、大きさ、色、形、画像の違いを見つける
- 文字は、文字列・大きさ・位置・色・行数を比べる
- OS 標準の部品は、位置だけを比べる
- 意図した差を承認し、ファイルに記録してレビューする
- どちらのプラットフォームも基準にできる

実機での実行、影やアニメーション、ひとつのプラットフォームでの経時的な変化の追跡は対象外です。経時的な変化には Roborazzi や swift-snapshot-testing を使ってください。

## はじめかた

JDK 17 以上が必要です。

1. **アプリ側の準備:** テストから共通のフォントを渡せる入口を作り、影を切れるようにします。
2. **描画:** Compose は Robolectric のテストで、SwiftUI はアプリをホストにした単体テストで描画し、取得結果を書き出します。
3. **比べる:** Gradle プラグインの `twinshotCompare` タスクか、`twinshot compare` コマンドで比べます。
4. **承認:** 意図した差は `twinshot approve` で記録し、コミットしてレビューします。

詳しくは [使い方](docs/usage.md) を参照してください。

## ドキュメント

- [使い方](docs/usage.md)：準備、描画、比較、承認、設定、出力
- [CI](docs/ci.md)：GitHub Actions で比べ、結果を PR に表示する
- [仕組み](docs/how-it-works.md)：何をどう比べるか、指摘の種類
- [制限事項](docs/limitations.md)
- [取得形式](docs/capture-format.md)
- [サンプル](examples/README.md)

## ライセンス

[Apache-2.0](LICENSE)。テスト用フォント（[`fonts/`](fonts/)）は Noto Sans を改変したもので、[SIL Open Font License](fonts/OFL.txt) に従います。
