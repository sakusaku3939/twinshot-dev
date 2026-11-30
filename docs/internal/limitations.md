> [!CAUTION]
> INTERNAL (twinshot-dev only): 内部用のメモです。OSS 版（twinshot）へ移行しないでください。

# 制限事項

## フォントと描画

- 文字サイズは整数にしてください。端数があると行の高さが整数の画素にならず、長い画面ではずれが積み重なります。
- テスト用フォントの行の設定は、3倍の解像度を前提にしています。
- 同梱のテスト用フォントは、ラテン、ギリシャ、キリル文字に対応しています。日本語の文字を加えたものは`fonts/make_test_fonts.py --japanese`で`fonts/japanese/`に作ります（約6MB/太さ、リポジトリには含めない）。
- テスト用フォントにない文字（絵文字など）を描く画面は、キャプチャがエラーになり、比べられません。
- 両OSとも、すべてのフォントをテスト用フォントに置き換えます。フォントで描くアイコン（アイコンフォント）も置き換わり、正しく描かれない見込みです（未確認）。
- 影とぼかしは比べません。影を無効にして描画してください。
- iOSでは、高さか幅が8192画素を超える描画は真っ白になるので、キャプチャの時点で拒否します。長い画面は分けてください。

## iOSの内部API

- iOSの文字の読み取りは、SwiftUIの内部API（view-debug）に依存しています。確認したのはiOS 26.5です。
- OS標準のUIコンポーネントはUIKitの型で判定します。コンポーネントと型の対応はAppleが保証していません。iOSの更新でこの対応が変わると、[`NativeControlsTests`](../../ios/Tests/TwinshotCaptureTests/NativeControlsTests.swift)が失敗します。
- メニュー形式の選択は、選んだ値を表示するボタン（`UIButton`の`changesSelectionAsPrimaryAction`）を使って探します。`Gauge`はview-debugツリーの型名（`BaseGauge`）で探します。
- iOS 26以降、下部のツールバーは`UIToolbar`として画面に置かれません。そのため、表示中の画面の下側のセーフエリアとナビゲーションの画面の下側のセーフエリアの差から、下部ツールバーの高さを求めます。確認したのはiOS 26.5です。
- `#Preview`の一覧と中身には公開APIがありません。Swiftのランタイムの型情報（`PreviewRegistry`への準拠の記録）と、`DeveloperToolsSupport.Preview`のリフレクションで読み取っています。確認したのはXcode 27.2です。読み取れないときは、プレビューを飛ばさずエラーにします。画面名（`.twinshot(_:)`）は公開APIのPreferenceKeyで、各プレビューを一度レイアウトして読みます。

## 描かれない文字

- 描かれない文字は要素にしません。iOSでは`.hidden()`と`.opacity(0)`（`.redacted(reason: .privacy)`が元の文字にかけるものを含む）の中の文字、Androidでは`Modifier.alpha(0f)`と`Modifier.graphicsLayer(alpha = 0f)`の中の文字です。iOSはview-debugツリーの`_HiddenModifier`と`_OpacityEffect`、Androidは修飾子のインスペクタの値（Layout Inspectorが使う情報）で判定します。
- 次の書き方は判定できないため、描かれない文字も要素になります。
  - iOSの`ViewThatFits`で選ばれなかった候補。view-debugツリーには、選ばれた候補と、測って外れた候補が区別なく並びます（並び順も宣言順ではありません）。選んだ候補はレイアウトの内部状態にしかなく、ツリーの子と対応づけられません。
  - Androidの`Modifier.graphicsLayer { alpha = 0f }`（ラムダで値を設定する書き方）。値がラムダの中にあり、インスペクタの値に出ません。

## AndroidのMaterial 3のコンポーネント

- バー、タブ、セグメントボタン、日付と時刻の選択、検索バーは、コンポジションの情報（`androidx.compose.ui.tooling.data`、実験的API）で探します。関数名と、その関数本体のパッケージ名（`androidx.compose.material3`）のハッシュで識別します。Material 3で関数名が変わったり別のパッケージに移ったりすると見つけられなくなり、[`PlatformControlsTest`](../../android/capture/src/test/kotlin/dev/twinshot/capture/PlatformControlsTest.kt)が失敗します。
- 対応しているのは、[OS標準のUIコンポーネント](../platform-controls.md)の表にある安定版の関数です。Material 3 Expressiveのコンポーネント（`ShortNavigationBar`など）は探しません。
- 時刻の入力欄（`TimeInput`）は探しません。Robolectricでは、分の入力欄についてセマンティクスが返す位置が実際の描画位置より72dp下にずれており、コンポーネントの範囲と一致しないためです。入力欄は`textfield`として扱い、それ以外は画素で比べます。

## プレビュー

- 比べるのは、ほかの設定を持たない1つの状態のプレビューだけです。ダークモード、文字倍率、画面サイズなどのプレビューの設定とSwiftUIのtraitsは反映しません。
- Androidでは、`@Twinshot`を付けた関数の`@Preview`のうち、`widthDp`、`heightDp`、`uiMode`、`fontScale`、`locale`、`device`のないものを描画します。そうした`@Preview`がちょうど1つでなければエラーです。
- iOSでは、画面名を付けたプレビューにtraitsがあるとエラーです。
- iOSでは、プレビューが`.sheet`、`.fullScreenCover`、`.alert`で表示した中身は写りません。表示した画面はUIKitの別のビューコントローラーとして、画面とは別の階層に置かれます。アプリをホストにしたテストでは、ウィンドウごと描けば写りますが、位置（大きいシートは上端から62pt下）、角丸、背後の暗さ、`presentationDetents([.medium])`の浮いたシートの余白はOSが決めるので、中身をその場に描くAndroidのプレビューとは比べられません。ホストのないテストでは、表示がウィンドウに載りません。表示しているかどうかは公開APIの`presentedViewController`で調べ、キャプチャの`notes`に比べなかった範囲（`kind: unchecked`）として書きます。その画面は承認するまで合格にしません。確認したのはiOS 26.5です。
- iOSの`Text(date, style: .timer)`、`.relative`、`.offset`、`Text(timerInterval:)`は、view-debugツリーに文字列がありません（`StyledTextContentView`が文字列を持たず、元の`Text`の中身が`TimeDataFormattingStorage`）。表示は実行した時刻で変わるので、文字列のない文字として書き出し、比較では文字列を比べずに、比べなかった範囲の注記（`kind: unchecked`）を出します。その画面は承認するまで合格にしません。確認したのはiOS 26.5です。
- iOSのフォントの置き換えは、SwiftUIがフォントを作るCoreTextの`CTFontCreateWithFontDescriptor`を、`TwinshotFonts`が差し替えて行います（dyldのinterpose）。差し替えは起動時に読み込むライブラリにしか効かないので、`DYLD_INSERT_LIBRARIES`で読み込みます。xcodebuildで`TEST_RUNNER_DYLD_INSERT_LIBRARIES`を渡すときは、`__CURRENT_VALUE__:`で既存の値に追加します。上書きすると、Xcodeがテストを読み込むための値が消え、テストが起動しません。SwiftUIが別の関数でフォントを作るようになると、置き換えが効かなくなります。
- フォントの太さは、Medium以下をRegular、SemiboldをSemiBold、Bold以上をBoldに置き換えます。Androidでテスト用フォントの太さが選ばれる規則と同じです。斜体は、Androidと同じく0.25の傾きで合成します。
- Androidのフォントの置き換えは、Composeの`FontFamily.Resolver`をJVMのプロキシで実装しています。Kotlinからは継承できない（sealed）インターフェースのため、Composeの更新で動かなくなる可能性があります。

## 内部APIの検査

上の内容は[`platform-internals.yml`](../../.github/workflows/platform-internals.yml)で毎週月曜と手動で検査します。週次の実行が失敗すると、Issueを作ります（同じIssueが開いていればコメントを足します）。

- **iOS**：macOSランナーに入っている、iPhoneのシミュレータがあるすべてのXcode（ベータを含む）で、`NativeControlsTests`（OS標準のUIコンポーネントを見つけられるか）、`PreviewReadingTests`（SwiftUIとUIKitのプレビューの区別、traitsの有無、画面名を読めるか）、`FontReplacementTests`（システムフォント、文字スタイル、独自フォントがテスト用フォントと同じに描かれるか）、およびキャプチャを実行します。
- **Android**：`FontReplacementTest`（システム既定、組み込み、アプリ独自のフォントがテスト用フォントと同じに描かれるか）と`PlatformControlsTest`（Material 3のコンポーネントを見つけられるか）を、固定のComposeと最新のCompose（実行時だけ差し替え）で実行します。

## 判定

- 横に並んだ2段が別々にずれていく場合は、行をそろえられず、差として報告します。
- 末尾が省略記号で切れる文字は、切れる位置がプラットフォームごとに違うため差になります。承認してください。
- 重なり合う文字の範囲は、1つの範囲として扱います。
- ほかの要素に覆われて見えない文字は、比較から外してnotesに書きます。ただし、枠の大部分がほかの文字と重なる文字は、覆われているかを判定しません。
- 図形の大きさは、図形と周りの色がはっきり違うときだけ測ります。差の小さい図形や模様のある図形では、範囲と色だけを示します。
- 共有要素のオーバーレイ（`renderInSharedTransitionScopeOverlay`）で描くcomposableは、コンポーネント名が付かず座標で示します。
