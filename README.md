# twinshot

AndroidとiOSで同じ画面を作ったとき、移植先が同じ見た目になっているかを確かめるツールです。

両方の画面を同じテスト用フォントで描画し、画素で比べます。文字の字形とOS標準のコントロール（スイッチなど）はプラットフォームごとに異なるため、画素の比較から外して別に検査します。

![Androidを基準に、3か所の差を入れたiOSと、異なる画素を並べた例](docs/demo-report.png)

```
$ twinshot compare captures/android captures/ios
FAIL profile: 9 finding(s), 91% pixel-compared (text 8%, controls 1%)
  [pixels] area at (32, 165) 338x44 in ProfileScreen differs over 13446 dp² (#5B6CFF → #6C63FF)
  [text_position] text at (55, 251) 39x29 in ProfileScreen is offset by (+1.3, +0.0)
  ...
```

指摘ごとに、該当箇所の基準と検査対象を並べた画像も出力します。

![Followボタンの色の違いを、AndroidとiOSで並べた指摘の画像](docs/images/finding-button.png)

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
