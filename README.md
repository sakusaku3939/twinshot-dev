# twinshot

AndroidとiOSで同じ画面を作ったとき、移植先が同じ見た目になっているかを確かめるツールです。

両方の画面を同じテスト用フォントで描画し、画素で比べます。文字の字形とOS標準のコントロール（スイッチなど）はプラットフォームごとに異なるため、画素の比較から外して別に検査します。

![JetsnackのSnackDetail画面（左、Android）と、そのSwiftUI移植版（中、iOS）を比べた結果。右は異なる画素](docs/images/report-screen.png)
<sub>例：[Jetsnack](https://github.com/android/compose-samples/tree/main/Jetsnack)（Android）と[SwiftUI移植版](examples/jetsnack)（iOS）</sub>

```
$ twinshot compare captures/android captures/ios
FAIL detail: 11 finding(s), 73% pixel-compared (text 27%, controls 0%)
  [spacing] the target has 3.7 dp less vertical space at y=0
  [pixels] area at (10, 4) 48x48 in Resolved in SnackDetailScreen differs over 779 dp² (#5456AC → #757DF5); the shape at (10, 4) 48x48 is drawn 36x36 at (16, 10) in the target
  ...
```

指摘ごとに、該当箇所の基準と検査対象を並べた画像も出力します。

![戻るボタンの円が、Androidでは48dp、iOSでは36dpで描かれている指摘の画像](docs/images/finding.png)

## 主な機能

### 対応

- AndroidとiOSの双方向比較：レイアウト、色、形、画像
- 文字の比較：文字列、サイズ、位置、色、行数
- OS標準コントロールの位置比較
- 意図した差の承認と記録

### 非対応

- 実機での実行
- 影、アニメーションの比較
- 同じプラットフォームでの変更前後の比較

## クイックスタート

JDK 17以上が必要です。

1. **アプリ側の準備**：テストで共通のフォントを指定し、影を無効にできるようにします。
2. **描画**：ComposeはRobolectricのテストで、SwiftUIはアプリをホストにした単体テストで描画し、キャプチャを書き出します。
3. **比べる**：Gradleプラグインの`twinshotCompare`タスクか、`twinshot compare`コマンドで比べます。
4. **承認**：意図した差は`twinshot approve`で記録し、コミットしてレビューします。

## ドキュメント

- [利用ガイド](docs/usage.md)
- [GitHub Actions連携](docs/ci.md)
- [比較の仕組み](docs/how-it-works.md)
- [キャプチャ形式](docs/capture-format.md)
- [サンプルアプリ](examples/README.md)

## ライセンス

[Apache-2.0](LICENSE)
