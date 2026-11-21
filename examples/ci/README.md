# CIの例

GitHub Actionsのワークフローの例です。使い方は[GitHub Actions連携](../../docs/ci.md)を参照してください。

| ファイル | 内容 |
|---|---|
| `twinshot-capture.yml` | 両プラットフォームで描画し、キャプチャを成果物にする（ほかの例から呼ぶ） |
| `twinshot-comment-images.yml` | 結果を画像付きでPRにコメントする |
| `twinshot-comment-approve.yml` | 上と同じで、指摘をチェックボックスで承認できるようにする |
| `twinshot-approve.yml` | チェックされた指摘を承認する |
| `twinshot-branch-report.yml` | レポートをブランチに置き、コメントからリンクする |
| `twinshot-pages.yml` | レポートをGitHub Pagesで公開し、コメントからリンクする |
| `twinshot-cleanup.yml` | PRを閉じたら、そのPRの画像とレポートを消す |
| `action.yml` | スクリプトとテスト用フォントの場所を出力する |
| `scripts/` | コメントを作るjq、コメントを書き込む`comment.sh`、ブランチに置く`push-dir.sh` |
