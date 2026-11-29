<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/logo-dark.svg">
    <img src="docs/images/logo-light.svg" alt="" width="96">
  </picture>
</p>

<h1 align="center">twinshot</h1>

<p align="center">AndroidとiOSのUIをスクリーンショットで比べ、OSごとの違いを除いたデザインの差分をAIエージェントが修正箇所を特定できる形で返せるVRT（Visual Regression Testing）ツール</p>

## 特長

twinshotは、元の画面と実装した画面を比較し、差分をAIエージェントに伝えます。

本ツールは次のような場面で使えます。

- iOSアプリを基準にAndroidへ移植する
- デザイン変更をiOS・Androidの両方に反映する

#### 📱 デザイン差分の検出

OSごとの見た目を保ちながら、レイアウトや配色のずれを確認できます。フォントの字形やOS標準のUIコンポーネント（スイッチ、スライダー、ナビゲーションバー、タブバーなど）の見た目の違いは除きます。

<p align="center">
  <img width="800" src="docs/images/report-screen.png" />
</p>

<p align="center">
  <sub>例：<a href="https://github.com/android/compose-samples/tree/main/Jetsnack">Jetsnack</a>（Android）と<a href="examples/jetsnack">SwiftUI移植版</a>（iOS）</sub>
</p>

#### 🤖 AIエージェントが直せる形で報告

差分の位置と内容を、座標とコンポーネント名付きのテキストで報告します。AIエージェントはこの情報をもとに修正箇所を特定し、比較対象のUIを元のデザインに合わせて修正できます。

```
$ twinshot compare captures/android captures/ios
FAIL detail: 11 finding(s), 73% pixel-compared (text 27%, controls 0%)
  [spacing] the target has 3.7 dp less vertical space at y=0
  [pixels] area at (10, 4) 48x48 in Resolved in SnackDetailScreen differs over 779 dp² (#5456AC → #757DF5); the shape at (10, 4) 48x48 is drawn 36x36 at (16, 10) in the target
  ...
```

差分ごとに、基準と比較対象の該当箇所を並べた画像も出力します。`--html`を付けると、差分の一覧と画像を1ページのHTMLレポートにまとめます。

![戻るボタンの円が、Androidでは48dp、iOSでは36dpで描かれている差分の画像](docs/images/finding.png)

#### ⚡ エミュレータ不要

AndroidはJVM上で、iOSはシミュレータ上でテストを実行し、それぞれの画面のスクリーンショットを撮影します。各画面はプレビューから直接描画して比較します。

## 主な機能

### 対応

- AndroidとiOSの双方向での比較（レイアウト、色、形、画像）
- 文字の比較（文字列、サイズ、位置、色、行数）
- OS標準のUIコンポーネントの配置の比較
- AIエージェントによる修正に向けた、差分の座標とコンポーネント名の報告 → [Agent Skills](skills/twinshot/SKILL.md)
- 意図した差分を残すための人間の承認・記録

### 非対応

- 実機での実行
- 影、アニメーションの比較
- 同じプラットフォームでの変更前後の比較

## クイックスタート

JDK 17以上が必要です。詳しくは[利用ガイド](docs/usage.md)を参照してください。

### 🆕 新規アプリへの導入

1. **[アプリ側の準備](docs/usage.md#1-アプリ側の準備)**：両OSのプレビューに同じ画面名（Android`@Twinshot("cart")`、iOS`.twinshot("cart")`）を付けます。
2. **[描画](docs/usage.md#2-描画)**：画面名を付けたプレビューをテストで描画します。
3. **[比べる](docs/usage.md#3-比べる)**：`twinshot compare`で比べます。
4. **[承認](docs/usage.md#4-承認)**：意図した差分を`twinshot approve`で記録します。

### 🔄 既存アプリへの導入

1. `all`を指定して、すべてのプレビューを描画します。
2. [`twinshot pair`](docs/usage.md#既存アプリへの導入)で、対応するプレビューの候補を探します。
3. 正しい組の両側に同じ画面名を付けます。
4. 以降は新規アプリと同じです。

## GitHub Actions連携

PRごとに比較し、結果をPRに表示します。

- **PRコメント**：差分の画像をコメントに表示します。チェックボックスにチェックを入れると、その差分を承認できます。
- **専用ブランチ / GitHub Pages**：画像付きのレポートを専用ブランチのMarkdownやGitHub Pagesに置き、PRからリンクします。

設定方法は[GitHub Actions連携](docs/ci.md)を参照してください。

## ドキュメント

- [利用ガイド](docs/usage.md)
- [GitHub Actions連携](docs/ci.md)
- [比較の仕組み](docs/how-it-works.md)
- [OS標準のUIコンポーネント](docs/platform-controls.md)
- [キャプチャ形式](docs/capture-format.md)

## ライセンス

[Apache-2.0](LICENSE)
