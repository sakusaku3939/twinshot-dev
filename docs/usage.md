# 利用ガイド

## インストール

JDK 17以上が必要です。

### Gradleプラグイン

twinshotのリポジトリをcloneし、`jvm/`をビルドに取り込んで使います。

```kotlin
// settings.gradle.kts
pluginManagement { includeBuild("path/to/twinshot/jvm") }
includeBuild("path/to/twinshot/jvm")
```

```kotlin
// build.gradle.kts
plugins { id("dev.twinshot") }

twinshot {
    base.set(file("captures/android"))
    target.set(file("captures/ios"))
    approvals.set(file("twinshot-approvals"))  // 任意
}
```

`./gradlew twinshotCompare`で比べ、結果を`build/twinshot/`に書き出します。合格でない画面（未承認の差分がある、または比べなかった範囲がある）があるとタスクは失敗します。ほかに`config`、`out`、`html`（既定はtrue）、`screens`を指定できます。

### コマンド

```sh
jvm/gradlew -p jvm :twinshot-core:installDist
```

`jvm/core/build/install/twinshot/bin/twinshot`にコマンドが生成されます。

## 1. アプリ側の準備

比べる画面のプレビューに、両OSで同じ画面名を付けます。twinshotはこの画面名で両OSのプレビューを対応付けます。プレビューの名前は変えません。

**Android**

```kotlin
@Preview("default")
@Twinshot("profile")
@Composable
private fun ProfilePreview() { ... }
```

**iOS**

```swift
#Preview("Profile") {
    ProfileScreen()
        .twinshot("profile")
}
```

画面名はアプリ本体のコードに書くので、その定義だけを入れた小さなライブラリをアプリに追加します。

- **Android**：`android/annotations`（`@Twinshot`の定義だけ）を`implementation`で追加します（[例](../examples/android/app/build.gradle.kts)）。
- **iOS**：Swiftパッケージの`TwinshotMarker`（`.twinshot(_:)`だけ）をアプリのターゲットに追加します。描画の仕組み（`TwinshotCapture`）はテストのターゲットにだけ追加します（[例](../examples/ios/project.yml)）。

プレビューは次の条件で描画します。

- **画面サイズ**：テストで決めた大きさで描画します。
- **外観**：端末の設定にかかわらず、ライトモードで描画します。
- **プレビューの設定**：ダークモードや文字倍率などの設定、SwiftUIのtraitsは使いません。Androidで1つの関数に`@Preview`が複数あるときは、設定のないものを描画します。
- **フォント**：両OSとも、すべてのフォント指定をテスト用フォントに置き換えます。アプリのフォント指定は変えなくてかまいません。
- **日本語**：同梱のテスト用フォントには日本語の文字がありません。日本語のあるアプリは、`uv run --with fonttools python fonts/make_test_fonts.py --japanese`で日本語の文字を加えたテスト用フォントを`fonts/japanese/`に作り、このディレクトリをフォントのディレクトリ（`twinshot.fonts`、`TWINSHOT_FONTS`）に指定します。
- **テスト用フォントにない文字**：画面に描かれる文字にテスト用フォントにない文字があると、その画面のキャプチャはエラーになり、何も書き出しません。各OSのシステムフォントで描かれ、フォントの違いだけで差分が出るためです。エラーには、文字（`"設" (U+8A2D)`）、その文字を含む文字列と位置、指定するフォントのディレクトリが出ます。

  ```
  the test font in path/to/twinshot/fonts has no glyph for:
    "設" (U+8A2D), "定" (U+5B9A) in text "設定 1 / 3" at (16.0, 40.0)
  for Japanese text, make the test fonts with Japanese glyphs (uv run --with fonttools python fonts/make_test_fonts.py --japanese) and set twinshot.fonts to path/to/twinshot/fonts/japanese
  ```

  日本語の文字を加えたテスト用フォントにもない文字（絵文字など）は、どのフォントのディレクトリを指定してもエラーになります。プレビューで表示する文字を、テスト用フォントにある文字にしてください。

文字サイズは整数にし、テストでは影を無効にしてください。

### シートの中身（iOS）

iOSでは、プレビューが`.sheet`（`presentationDetents`付きを含む）、`.fullScreenCover`、`.alert`で表示した中身はキャプチャに写りません。写るのは、シートを表示した元の画面だけです。シートはUIKitが画面とは別に配置して描き、その位置、角丸、背後を暗くする表示はOSが決めるため、もう一方のOSの画面と同じ位置に描けないからです。

シートの中身を比べるときは、`.sheet`で包まず、中身のビューを直接プレビューに書きます。Androidのプレビューも、シートの中身を直接描く形にそろえます。

```swift
// 中身が写らない
#Preview {
    AlarmScreen()
        .sheet(isPresented: .constant(true)) { NotificationHelpSheet() }
        .twinshot("notification-help")
}

// 中身が写る
#Preview {
    NotificationHelpSheet()
        .twinshot("notification-help")
}
```

プレビューがシートなどを表示していると、`twinshot compare`は、その側の「比べなかった範囲」の注記（`kind: unchecked`）を出します。差分がなくても、その画面は合格ではなく`UNVERIFIED`になり、終了コードは1です。

```
UNVERIFIED notification-help: 0 finding(s), 1 not compared, 97% pixel-compared (text 1%, controls 2%)
  [unchecked] in the target: the preview presents a sheet; presented content is not captured, only the screen under it; preview that content directly to compare it
```

プレビューを中身を直接描く形に直すか、中身を人が確かめたうえで[承認](#4-承認)します。

## 2. 描画

画面名を付けたプレビューを、テストで1つずつ描画します。テストは1回書けば済み、プレビューを足しても書き足す必要はありません。

### Android

Robolectricで描画します（`android/capture`）。プレビューは[ComposablePreviewScanner](https://github.com/sergio-sastre/ComposablePreviewScanner)で探します。

```kotlin
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w402dp-h874dp-xxhdpi")
class PreviewCaptureTest(private val preview: TwinshotPreview) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun previews() = TwinshotPreviews.scan("com.example.app")
    }

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun capture() = TwinshotPreviews.capture(rule, preview)
}
```

テストのタスクには、システムプロパティ`twinshot.out`（出力先）と`twinshot.fonts`（テスト用フォントのディレクトリ）を設定します（[例](../examples/android/app/build.gradle.kts)）。`twinshot.sources`にアプリのソースディレクトリを渡すと、差分にcomposableの名前とソースの行番号が付きます（例：`in Icon (Snacks.kt:121) in Row > IconButton`）。

プレビューの外側に必要なもの（画面が読むCompositionLocalなど）があるときは、`capture`の最後の引数で、すべてのプレビューをまとめて包みます（[Jetsnackの例](../examples/jetsnack/android/PreviewCaptureTest.kt)）。

### iOS

アプリをホストにした単体テストで、Swiftパッケージの`TwinshotCapture`を使います。画面名を読むため、画面名のないプレビューも一度だけレイアウトします。

```swift
func testPreviews() throws {
    try Twinshot.capturePreviews(size: CGSize(width: 402, height: 874))
}
```

プレビューの外側に必要なもの（画面が読む環境値など）があるときは、最後の引数で、すべてのプレビューをまとめて包みます。

テストのターゲットには`TwinshotCapture`と`TwinshotFonts`を追加します。テストは次の環境変数を付けて実行します。

- **`DYLD_INSERT_LIBRARIES`**：`TwinshotFonts`を読み込み、すべてのフォントをテスト用フォントに置き換えます。読み込まれていないと、キャプチャはエラーで止まります。
- **`SWIFTUI_VIEW_DEBUG=287`**：文字の位置を読み取るために必要です。
- **`TWINSHOT_OUT`**、**`TWINSHOT_FONTS`**：出力先と、テスト用フォントのディレクトリです。

#### コマンドで実行する

xcodebuildでは、環境変数の先頭に`TEST_RUNNER_`を付けます。

```sh
TEST_RUNNER_DYLD_INSERT_LIBRARIES="__CURRENT_VALUE__:$PWD/build/Build/Products/Debug-iphonesimulator/PackageFrameworks/TwinshotFonts.framework/TwinshotFonts" \
TEST_RUNNER_SWIFTUI_VIEW_DEBUG=287 \
TEST_RUNNER_TWINSHOT_OUT="$PWD/captures/ios" \
TEST_RUNNER_TWINSHOT_FONTS="path/to/twinshot/fonts" \
xcodebuild test -scheme App -destination 'platform=iOS Simulator,name=iPhone 17 Pro' -derivedDataPath build
```

`DYLD_INSERT_LIBRARIES`は、`__CURRENT_VALUE__:`を付けてXcodeが設定する値に追加します。`TwinshotFonts`は`-derivedDataPath`の下に作られます。

#### Xcodeの画面から実行する

1. Edit Scheme > Test > Argumentsを開きます。
2. 「Use the Run action's arguments and environment variables」のチェックを外します。
3. 「Expand Variables Based On」でアプリのターゲットを選びます。
4. Environment Variablesに次を追加します。

| 名前 | 値 |
|---|---|
| `DYLD_INSERT_LIBRARIES` | `$(BUILT_PRODUCTS_DIR)/PackageFrameworks/TwinshotFonts.framework/TwinshotFonts` |
| `SWIFTUI_VIEW_DEBUG` | `287` |
| `TWINSHOT_OUT` | 出力先のパス |
| `TWINSHOT_FONTS` | テスト用フォントのディレクトリ |

#### GitHub Actionsで実行する

[CIの例](../examples/ci/twinshot-capture.yml)に環境変数が入っています。プロジェクト名、スキーム名、テストのターゲット名、シミュレータを書き換えるだけで使えます。`-derivedDataPath`を変えるときは、`TwinshotFonts`のパスも合わせます。詳しくは[GitHub Actions連携](ci.md)を参照してください。

## 3. 比べる

```sh
twinshot compare captures/android captures/ios --approvals twinshot-approvals --html
```

1つ目の引数が基準です。

画面ごとに、次のどれかを表示します（`report.json`の`status`）。

| 表示 | `status` | 意味 |
|---|---|---|
| `FAIL` | `fail` | 未承認の差分がある |
| `UNVERIFIED` | `unverified` | 差分は見つからなかったが、比べなかった範囲（未承認の`unchecked`の注記）がある |
| `PASS` | `pass` | 未承認の差分も、比べなかった範囲もない |

比べなかった範囲は、見ていないので合格にはしません。人が確かめたら承認します。

| 終了コード | 意味 |
|---|---|
| 0 | すべての画面が`PASS`で、画面の欠落がない |
| 1 | `FAIL`か`UNVERIFIED`の画面がある、または画面が欠けている |
| 2 | 入力の誤り、またはツールの異常終了 |

出力先（既定は`twinshot-out/`）に次を書き出します。

- `report.json`：全体と画面ごとの判定（`status`）、差分（`findings`）、注記（`notes`）。注記の`kind`は、比べなかった範囲が`unchecked`、判定に関係しない記録が`info`です（[注記と判定](how-it-works.md#注記と判定)）
- `<画面>.png`：基準、比較対象、異なる画素を並べた画像。比較から外した範囲を色で示します（文字は青、OS標準のUIコンポーネントはオレンジ）。OS標準のUIコンポーネントがある側には枠と種類名（`navbar`など）を描きます
- `findings/<id>.png`：差分ごとに、該当箇所の基準と比較対象を並べた画像
- `report.html`（`--html`のとき）：差分と画像を1ページにまとめたもの

![report.htmlの例（JetsnackのSnackDetail画面）。差分ごとに、基準と比較対象の該当箇所が並ぶ](images/report-html.png)

## 4. 承認

```sh
twinshot approve captures/android captures/ios \
    --approvals twinshot-approvals --reason "iOS uses its own back chevron"
```

未承認の差分を、両側の切り出し画像と一緒に`twinshot-approvals/`に記録します。このディレクトリをコミットし、PRでレビューしてください。`--finding <id>`で差分を1件ずつ、`--check <種類>`で種類ごとに選べます。

比べなかった範囲の注記（`kind: unchecked`）も、同じコマンドで承認します。承認は、その範囲を人が確かめたという記録です。注記の`id`を`--finding`に渡すか、`--check unchecked`で注記だけを選べます。承認した注記は、文言が同じあいだ合格として扱います。

AIエージェントには、人が指示したときに`approve`を実行させます。承認のディレクトリは、CODEOWNERSなどで人のレビューを必須にしてください。

## 既存アプリへの導入

すでにプレビューがあるアプリでは、導入するときに1回だけ、両OSで対応するプレビューを探して画面名を付けます。

### 1. 全プレビューを書き出す

`all`を指定すると、画面名のないプレビューも描画します。

**Android**

```kotlin
fun previews() = TwinshotPreviews.scan("com.example.app", all = true)
```

**iOS**

```swift
try Twinshot.capturePreviews(size: CGSize(width: 402, height: 874), all: true) { ... }
```

画面名のないプレビューは、Androidでは関数名、iOSではファイルと行を画面名にして書き出します。ダークモードなどの設定やtraitsを持つプレビューは、ほかのプレビューの変種として除きます。

![Jetsnackで描画した例。Androidは22件、iOSは2件のプレビューが書き出される](images/pair-captures.png)

### 2. `twinshot pair`で対応する組を探す

```
$ twinshot pair captures/android captures/ios
CartKt.CartPreview[default] <-> CartScreen.swift:165  (text 0.91, image 1.00)
  mark both previews as "cart"
SnackDetailKt.SnackDetailPreview[default] <-> SnackDetailScreen.swift:268  (text 0.63, image 1.00)
  mark both previews as "snack-detail"
no candidate in the target for ButtonKt.ButtonPreview[default]
...
```

片側にしかない画面どうしを、表示している文字列（`text`）と画像（`image`）の近さで組にし、付ける画面名を提案します。どちらも1に近いほど似ています。相手が見つからない画面は`no candidate`と表示します。

![提案された2つの組。左がカート画面、右が商品詳細画面で、それぞれAndroidとiOSのキャプチャが並ぶ](images/pair-suggestion.png)

### 3. 両側に同じ画面名を付ける

組が正しいかをキャプチャで確かめ、両側のプレビューに同じ画面名を付けます。画面名は提案と違ってもかまいません。`pair`はファイルを書き換えません。

**Android**

```kotlin
@Preview("default")
@Twinshot("cart")
@Composable
private fun CartPreview() { ... }
```

**iOS**

```swift
#Preview {
    CartScreen()
        .twinshot("cart")
}
```

### 4. 対応漏れがないか確かめる

`all`を外して描画し直し、`twinshot compare`を実行します。

```sh
twinshot compare captures/android captures/ios
```

片側だけの画面がなければ完了です。片側にだけ画面名を付けた画面や、両側で画面名が食い違った画面は、次のように報告されます（`detail`と`snack-detail`が食い違った例）。

```
FAIL detail: screen is not in the target
FAIL snack-detail: screen is only in the target
```

導入した後に画面を足すときは、両OSのプレビューに同じ画面名を付けます。片側にだけ画面名を付けた画面は`compare`で報告されるので、そのときも`pair`で相手の候補を探せます。

## 設定

`--config`で`twinshot.toml`を渡せます。

| 項目 | 既定 | 意味 |
|---|---|---|
| `position` | 2.0 | OS標準のUIコンポーネントの位置の許容差（dp/pt） |
| `text_position` | 1.0 | 文字の位置の許容差（dp/pt） |
| `size` | 2.0 | 文字の大きさの許容差（dp/pt） |
| `color_delta_e` | 3.0 | 色の許容差（CIELAB ΔE） |
| `min_cluster_area` | 6.0 | 画素の差分として報告する、連結領域の最小面積（dp²） |

```toml
[tolerance]
color_delta_e = 3.0
```
