# CI の例

GitHub Actions のワークフローの例です。使い方は [CI](../../docs/ci.md) を参照してください。

| ファイル | 内容 |
|---|---|
| `twinshot-capture.yml` | 両プラットフォームで描画し、取得結果を成果物にする（ほかの例から呼ぶ） |
| `twinshot-comment-images.yml` | 結果を画像付きで PR にコメントする |
| `twinshot-comment-approve.yml` | 上と同じで、指摘をチェックボックスで承認できるようにする |
| `twinshot-approve.yml` | チェックされた指摘を承認する |
| `twinshot-branch-report.yml` | レポートをブランチに置き、コメントからリンクする |
| `twinshot-pages.yml` | レポートを GitHub Pages で公開し、コメントからリンクする |
| `twinshot-cleanup.yml` | PR を閉じたら、その PR の画像とレポートを消す |
| `action.yml` | スクリプトとテスト用フォントの場所を出力する |
| `scripts/` | コメントを作る jq、コメントを書き込む `comment.sh`、ブランチに置く `push-dir.sh` |
