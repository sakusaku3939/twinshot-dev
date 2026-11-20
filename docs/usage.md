# 使い方

## インストール

JDK 17以上が必要です。Android Studioに同梱のJDKでも動きます。

### Gradleプラグイン

twinshotのリポジトリを取り出し、`jvm/`をビルドに取り込んで使います。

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

`./gradlew twinshotCompare`で比べ、結果を`build/twinshot/`に書き出します。未承認の指摘があるとタスクは失敗します。ほかに`config`、`out`、`html`（既定はtrue）、`screens`を指定できます。

### コマンド

```sh
jvm/gradlew -p jvm :twinshot-core:installDist
```

`jvm/core/build/install/twinshot/bin/twinshot`が作られます。これが`twinshot`コマンドです。

## 1. アプリ側の準備

アプリは製品のフォントのまま動かし、テストのときだけ、1か所の入口から共通のテスト用フォントを渡せるようにします。

- **Compose**：テーマのcomposableで`LocalTextStyle`にフォントファミリーを渡し、テストでもそのテーマを使う
- **SwiftUI**：文字のスタイルを、環境値からフォントを読む1つのmodifierに集める（[`AppFont.swift`](../examples/ios/ProfileApp/AppFont.swift)）

文字サイズは整数にしてください。影は比較の対象外なので、テストでは影を描かずに描画できるようにしてください。

## 2. 描画

画面の名前は両側でそろえます。twinshotは出力ディレクトリの名前で画面を対応付けます。

### Android

Robolectricで描きます（`android/capture`）。

```kotlin
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w402dp-h874dp-xxhdpi")
class CaptureTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun profile() = Twinshot.capture(rule, File(out, "profile")) {
        AppTheme(testFont) { ProfileScreen() }
    }
}
```

`sources`にアプリのソースディレクトリを渡すと、指摘にcomposableの名前と行が付きます（例：`in Icon (Snacks.kt:121) in Row > IconButton`）。

### iOS

アプリをホストにした単体テストで、`TwinshotCapture` Swiftパッケージを使います。テスト用フォントを登録してから描画します。

```swift
func testProfile() throws {
    try Twinshot.capture(
        size: CGSize(width: 402, height: 874),
        to: URL(fileURLWithPath: out).appendingPathComponent("profile")
    ) {
        ProfileScreen().environment(\.appFontFaces, testFaces)
    }
}
```

テストは環境変数`SWIFTUI_VIEW_DEBUG=287`を付けて起動します。xcodebuildでは`TEST_RUNNER_SWIFTUI_VIEW_DEBUG=287`を設定します。

## 3. 比べる

```sh
twinshot compare captures/android captures/ios --approvals twinshot-approvals --html
```

1つ目の引数が基準です。

| 終了コード | 意味 |
|---|---|
| 0 | すべての指摘が承認済み |
| 1 | 未承認の指摘がある、または画面が欠けている |
| 2 | 入力の誤り、またはツールの異常終了 |

出力先（既定は`twinshot-out/`）に次を書き出します。

- `report.json`：画面ごとの指摘（`findings`）と注記（`notes`）
- `<画面>.png`：基準、検査対象、異なる画素を並べた画像
- `findings/<id>.png`：指摘ごとに、該当箇所の基準と検査対象を並べた画像
- `report.html`（`--html`のとき）：指摘と画像を1ページにまとめたもの

## 4. 承認

```sh
twinshot approve captures/android captures/ios \
    --approvals twinshot-approvals --reason "iOS uses its own back chevron"
```

未承認の指摘を、両側の切り出し画像と一緒に`twinshot-approvals/`に記録します。このディレクトリをコミットし、PRでレビューしてください。`--finding <id>`で指摘を1件ずつ、`--check <種類>`で種類ごとに選べます。

承認は、切り出し画像が変わらない間だけ有効です。同じ場所に後から入った変更は、また指摘されます。

`approve`をコーディングエージェントに実行させないでください。どんな差でも合格にできてしまいます。承認のディレクトリは、CODEOWNERSなどで人のレビューを必須にしてください。

## 設定

`--config`で`twinshot.toml`を渡せます。

| 項目 | 既定 | 意味 |
|---|---|---|
| `position` | 2.0 | 標準部品の位置の許容差（dp/pt） |
| `text_position` | 1.0 | 文字の位置の許容差（dp/pt） |
| `size` | 2.0 | 文字の大きさの許容差（dp/pt） |
| `color_delta_e` | 3.0 | 色の許容差（CIELAB ΔE） |
| `min_cluster_area` | 6.0 | 不合格にする、つながった差の面積（dp²） |

```toml
[tolerance]
color_delta_e = 3.0
```
