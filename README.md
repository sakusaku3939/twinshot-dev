# twinshot

iOS と Android の UI が見た目どおりに移植できているかを確かめるツールです。

画面を一方のプラットフォームからもう一方へ移植したとき、移植先が同じ*見た目*になっているか（レイアウト、余白、大きさ、色、形、画像、文字）を調べます。プラットフォームごとに違って当然の部分、つまり字形の描画と OS 標準の部品（スイッチ、ピッカーなど）は比較から外します。

どちらのプラットフォームも基準にできます。**要素の ID は不要です**。画面を両側で同じテスト用フォントを使って単体描画し、文字と OS 標準の部品を除いて画素単位で比べます。フォントの差し替えと影の無効化は、アプリ側に用意した入口を通してテストから行います。iOS の取得部分は、文字と部品の枠を読むために SwiftUI の内部 API（view-debug）を使います。意図した差は一度だけ承認し、コードと同じようにレビューされるファイルに記録します。

![Android を基準に、3か所の差を入れた iOS と、異なる画素を並べた例](docs/demo-report.png)

```
$ twinshot compare captures/android captures/ios
FAIL profile: 9 finding(s), 91% pixel-compared (text 8%, controls 1%)
  [pixels] area at (32, 165) 338x44 in ProfileScreen differs over 13446 dp² (#5B6CFF → #6C63FF)
  [pixels] area at (127, 241) 7x69 in ProfileScreen differs over 160 dp² (#F4F5FA → #FFFFFF); in the target it is offset by (+3, +0)
  [pixels] area at (268, 241) 7x69 in ProfileScreen differs over 160 dp² (#F4F5FA → #FFFFFF); in the target it is offset by (-3, +0)
  [pixels] area at (142, 257) 1x37 in ProfileScreen differs over 24 dp² (#F4F5FA → #FFFFFF); in the target it is offset by (-1, +0)
  [pixels] area at (259, 257) 1x37 in ProfileScreen differs over 24 dp² (#F4F5FA → #FFFFFF); in the target it is offset by (+1, +0)
  [pixels] area at (152, 325) 56x56 in ProfileScreen differs over 2968 dp² (#06D6A0 → #2EC4B6)
  [text_position] text at (55, 251) 39x29 in ProfileScreen is offset by (+1.3, +0.0)
  [text_position] text at (308, 251) 39x29 in ProfileScreen is offset by (-1.3, +0.0)
  [text_position] text at (296, 280) 63x20 in ProfileScreen is offset by (-1.3, +0.0)
```

> 状態：試作段階です。検証済みの画面は[制限事項](#制限事項)を参照してください。

## 対象範囲

| 対象 | 対象外 |
|---|---|
| 固定データで単体描画した Jetpack Compose と SwiftUI の画面 | 実機やエミュレータでのアプリの実行 |
| レイアウト、余白、大きさ、塗り、枠線、線、画像 | ステータスバー、セーフエリア、システムのナビゲーション、ダイアログ、キーボード |
| 文字：文字列、描画された大きさ、位置、色、行数 | 字形の描画と、製品で使うフォント |
| OS 標準の部品：位置 | 部品の見た目（プラットフォームが決めるもの） |
| 意図した差の承認 | 影、ぼかし、アニメーション、画面遷移、押下時の表示 |
| | 一方のプラットフォームでの経時的な変化の追跡（Roborazzi、swift-snapshot-testing などを使う） |

## 仕組み

合否は画面全体を1回、画素で比べるだけで決まります。画面の構造は推測しないので、カード、写真、グラデーション、細い線、重なりをすべて同じ扱いで比べます。

1. **描画する。** 各画面を、両プラットフォームとも同じ論理サイズと3倍の解像度（例：402×874）で、端末を使わずに描画します。Compose は Robolectric で JVM 上に、SwiftUI は単体テストの中で `UIHostingController` を使って描きます。両側で同じテスト用フォント（Noto Sans Twinshot、[`fonts/`](fonts/)）を使うので、文字が同じ幅を取ります。このフォントは、3倍のときに各行の高さがちょうど整数の画素になるよう調整してあります。Android は行ごとに、iOS は段落の合計で端数を丸めるため、行の高さに端数があると、段落ごとに1画素ずつずれていくからです。
2. **文字と標準部品を見つける。**
   - Android：Compose の公開されたセマンティクス情報から、文字の枠と標準部品を取得します。
   - iOS：1回描画し、SwiftUI の内部の view-debug ツリーから、文字の枠、表示される文字列、アプリのビューの名前を読み取ります。List や Form の行も含め、すべての hosting view をたどります。標準部品は、描画後のビュー階層を UIKit のクラス（`UISwitch`、`UISlider` など）で探します。
3. **除外する。** *両側*の文字と標準部品の範囲を、両方の画像で比較から外します。
4. **画素を比べる。** 画面の解像度のまま、ある画素の色が、相手の画像の1dp以内にある色の範囲から `color_delta_e` より大きく外れていれば「異なる」とします。これを両方向で調べます。アンチエイリアスのかかった縁は周囲の色の混ざりなので範囲に収まりますが、塗りの色の変更、1dpの線、動いた図形は収まりません。
5. **面積で不合格にする。** つながった異なる画素の面積が `min_cluster_area` に達したとき、または1つの図形（例えば24dpのアイコン）の上にある小さな差を合計して、その図形の5%に達したときに不合格にします。1段階大きく描かれたアイコンは、線に沿った細い差にしかならないためです。合否はここで確定し、これより後の処理で不合格が合格に変わることはありません。
6. **行をそろえる（不合格の画面だけ）。** 不合格の理由を説明するため、検査対象の行を基準にそろえます。直前の行をくり返すだけの余白の行は、1画素ずつ、どちら側でも読み飛ばせます。中身のある行は必ず一致させます。そのうえでもう一度比べます。余白が多い・少ない箇所は、その下がすべて異なるのではなく、1件の `spacing` として報告します。小さなずれが積み重なる場合（リストの各項目が少しずつ高いなど）は、1件のなだらかな `spacing` として報告します。
7. **説明する。** 近くの異なる範囲は1件の指摘にまとめ、座標、両側の色、含まれるアプリの部品名、ずらすと一致する場合はそのずれ量を添えます。範囲の中に、ほかより3倍以上強く異なる箇所があれば（わずかに色の違うグラデーションの上で、円が小さく描かれている場合など）、その箇所を別の指摘にし、図形の大きさが両側で違えば両方の位置と大きさを添えます。文字の範囲は、文言ではなく重なりで対応付けます。文字列は完全一致で比べ、描画された大きさ、位置、色、行数は別に検査します。折り返す文字は、改行の位置がプラットフォームで違うため、幅では比べません。描画の様子を測れなかった文字は notes に挙げますが、文字列の検査は行います。標準部品は位置で検査します。

## インストール

比較のコマンドは Kotlin（JVM）で書かれており、JDK 17 以上があれば動きます。Android Studio に同梱の JDK でも動きます。

Gradle から使う場合は、Gradle プラグイン `dev.twinshot` を使います。公開前のため、twinshot のリポジトリを取り出し、`settings.gradle.kts` で `jvm/` を取り込みます。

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

`./gradlew twinshotCompare` で比べ、`build/twinshot/` に `report.json`、画面ごとの PNG、`report.html` を出力します。未承認の指摘があればタスクが失敗します。このほか `config`（`twinshot.toml`）、`out`（出力先）、`html`（既定は true）、`screens`（比べる画面の名前）を指定できます。

コマンドとして使う場合は、次でビルドします。`jvm/core/build/install/twinshot/bin/twinshot` が、以下の `twinshot` コマンドです。

```sh
jvm/gradlew -p jvm :twinshot-core:installDist
```

## 使い方

### 1. フォントの差し替え口と、影を切る口をアプリに用意する

製品のコードは製品のフォントのまま使い、テストからは1か所の入口を通して共通のフォントを渡します。文字サイズは整数にしてください。端数のあるサイズは、一方のプラットフォームでわずかに広く組まれます。

影は対象外です（Robolectric は影を描かず、プラットフォームごとに描き方も違います）。フォントと同じように、テストでは影なしで描けるようにしておいてください。

- **Compose**：アプリのテーマの composable で `LocalTextStyle` にフォントファミリーを渡し、テストでもそのテーマを使います。
- **SwiftUI**：文字のスタイルを、環境値からフォントを読む1つの modifier に集めます（[`AppFont.swift`](examples/ios/ProfileApp/AppFont.swift) を参照）。

### 2. テストで画面を描画する

Android は Robolectric で描きます（`android/capture`）。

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

iOS は、アプリをホストにした単体テストで、`TwinshotCapture` Swift パッケージを使って描きます。テスト用フォントを登録してから画面を組み立てます。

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

iOS のテストプロセスは `SWIFTUI_VIEW_DEBUG=287` を付けて起動してください。xcodebuild を使う場合は、環境変数に `TEST_RUNNER_SWIFTUI_VIEW_DEBUG=287` を設定します（[開発](#開発)を参照）。

view-debug のデータがない場合や、文字のデータ形式が想定と違う場合は、取得を明示的に失敗させます。この依存はシミュレータ上のテストのためのもので、アプリ本体には入れません。

1回の呼び出しで、1つの取得ディレクトリを書き出します。画面の名前は両側でそろえてください。CLI は出力ディレクトリを名前で対応付けます。プレビューの名前が違っていても、対応する取得結果を同じ名前のディレクトリに書き出せば比べられます。

アプリのソースディレクトリを `sources` に渡すと、画面の各場所をアプリのどの composable が描いたかを記録します（Layout Inspector と同じく、Compose コンパイラがデバッグビルドに残すソース情報を使います）。指摘には `in Icon (Snacks.kt:121) in Row > IconButton` のように名前が付きます。新しい Compose（BOM 2026.09 で確認）で動きます。Compose 1.7 では何も記録されず、指摘は座標で示します。SwiftUI では、アプリのビュー名と親子関係を記録しますが、ソースのファイル名と行番号は記録しません。報告では、検査対象側の部品名を優先します。

### 3. 比べる

```sh
twinshot compare captures/android captures/ios --approvals twinshot-approvals
```

1つ目の引数が基準です。終了コードは、すべての指摘が承認済みなら 0、未承認の指摘があるか画面が欠けていれば 1、入力の誤り（`capture.json` の不備、整数でない倍率、画像の大きさと `size` × `scale` の不一致など）やツールの異常終了なら 2 です。1 は常に「画面に差がある」ことを表します。`twinshot-out/` には、`report.json` と画面ごとの PNG（基準、検査対象、異なる画素。文字は青、標準部品はオレンジで示します）を出力します。未承認の指摘ごとに、該当箇所の基準と検査対象を切り出して並べた画像を `findings/<id>.png` に出力します。`--html` を付けると、画面ごとの指摘（指摘ごとの画像付き）と PNG を1ページに並べた `report.html` も出力します。PNG は同じディレクトリから読むため、ディレクトリごと保存・共有してください。`report.json` の各画面には `findings`（指摘）と `notes` が入ります。`notes` は描画の様子を測れなかった文字と、ほかの要素に覆われて見えない文字の一覧で、不合格の理由にはなりません。

CI で比べて結果を成果物として残す方法は、[CI で比べて結果を残す](docs/ci.md)を参照してください。

### 4. 意図した差を承認する

```sh
twinshot approve captures/android captures/ios \
    --approvals twinshot-approvals --reason "iOS uses its own back chevron"
```

未承認の指摘を、両側の描画の切り出し画像と一緒に `twinshot-approvals/` に記録します。これをコミットし、何を承認したかをプルリクエストで人が確認します。承認は、両側の切り出し画像が同じように描画されている間だけ有効なので、同じ場所に後から入った変更を隠すことはありません。どの指摘にも当てはまらなくなった承認は notes に挙げます。

`report.json` の指摘にはそれぞれ `id`（画面・検査の種類・場所から作る短い値）があり、`--finding <id>` で個別に承認できます（`--check` で検査の種類ごとにも絞れます）。PR のコメントでチェックを入れて承認する CI の例は、[examples/ci](examples/ci/README.md) にあります。

`approve` をコーディングエージェントに実行させないでください。どんな差でも合格にできてしまいます。承認のディレクトリには、人によるレビューを必須にしてください（CODEOWNERS などで）。

## 指摘の種類

| 検査 | 意味 |
|---|---|
| `pixels` | つながった異なる画素が `min_cluster_area` に達した、または小さな図形の5%以上を覆った（`shape_share`）。両側の色と、ずらして説明できる場合はずれ量（`moved`）、図形の大きさが違う場合は両側の位置と大きさ（`shape`）を示す |
| `spacing` | 検査対象のある箇所で、縦の余白が1dpを超えて多い・少ない（`shift`）。または小さなずれが積み重なって1dpを超えた（`gradual`） |
| `text_missing` / `text_extra` | 文字の行が片側にしか描かれていない |
| `text_size` / `text_position` | 描画された文字の大きさ・位置が違う |
| `text_color` / `text_lines` | 文字の色・行数が違う |
| `text_content` | 対応する文字の範囲で文字列が違う（`expected`、`actual`）。Unicode の細かな違いも含む |
| `control_missing` / `control_extra` / `control_position` | 標準部品が片側にしかない、または位置がずれている |
| `canvas` | 描画結果の大きさが違う |

## 設定

`--config` で `twinshot.toml` を渡せます（省略可）。

```toml
[tolerance]
position = 2.0          # dp/pt, platform controls
text_position = 1.0     # dp/pt, drawn text
size = 2.0              # dp/pt, drawn text
color_delta_e = 3.0     # CIELAB ΔE
min_cluster_area = 6.0  # dp²
```

## 制限事項

- 検証したのは次の画面です：1組のサンプル画面（[`examples/`](examples/)）、Jetsnack（android/compose-samples）のホーム画面とその SwiftUI 移植版（ライト、ダーク、日本語の文言）、両プラットフォームで描いた日本語のテスト画面（長いリスト、折り返す段落、端数のある文字サイズ、行の高さの指定、2段組み）、15種類の合成画面（[`tests/test_patterns.py`](tests/test_patterns.py)）。
- 横に並んだ2段が別々にずれていく場合（片方の段だけ端数のある文字サイズを使うなど）はそろえられず、差として報告します。
- 端数のある文字サイズでは、行の高さが整数の画素にならないため、長い画面ではずれが積み重なり（なだらかな `spacing` として報告）、一方のプラットフォームで1文字あたり約0.15dp広く組まれます。テストでは整数のサイズを使ってください。
- テスト用フォントの行の設定は、3倍の解像度を前提にしています。
- iOS の文字の取得は、SwiftUI の内部 API（view-debug）と、そのツリーの内部の形式に依存します。検証したのは iOS 26.5 で、ほかのバージョンでは確認が必要です。回帰テストでは List、Form、遅延スタック、グリッド、入れ子のスクロール、ナビゲーションの中身、複数の書式が混ざった文字、Unicode の文字列を確かめています。UIKit が描くナビゲーションタイトルはこのツリーに現れないので、画素で比べます。
- 図形の大きさは、図形の色が周りと ΔE 10 を超えて違い、図形の中の色のばらつきが ΔE 20 以内の場合に測ります。薄い灰色の背景の上の白いカードのように差が小さい図形や、模様のある図形は測らず、範囲と色だけを示します。
- 文字の枠は画面内に切り詰めて扱います。枠のうちほかの文字と重ならない部分に、周りと色の違う画素が1つもない文字は、覆われて見えないものとして比較から外し、notes に挙げます（Compose のスワイプ操作の下にある文字など）。重ならない部分が枠の25%未満の文字は判定せず、見えているものとして扱います。
- 重なり合う文字の範囲は1つの範囲として扱います。独立に重ねた文字は、対応があいまいになることがあります。色の差が小さく、描画された大きさや色を測れない文字でも、文字列は検査します。
- 末尾が省略記号で切れる文字は、切れる位置がプラットフォームごとに違うため、差として報告されます。承認してください。
- アプリのフォントの入口を通らない文字（システムフォントの直接指定、絵文字、テスト用フォントにない文字）も、SwiftUI が公開していれば文字列と枠は記録しますが、フォントの違いによるレイアウトや描画の差が出ることがあります。画像の中の文字は画素としてだけ比べます。同梱のテスト用フォントはラテン、ギリシャ、キリル文字に対応しています。日本語用は `fonts/make_test_fonts.py --japanese` で作れます。
- iOS の標準部品は、SwiftUI が描画に使う UIKit のクラスで探しますが、この対応は Apple が保証していません。スイッチ、進捗表示、スライダー、ステッパー、セグメント、ホイール、日付選択、入力欄は [`NativeControlsTests`](ios/Tests/TwinshotCaptureTests/NativeControlsTests.swift) で確認しており、iOS の更新で対応が変わるとこのテストが失敗します。メニュー形式の選択（`.pickerStyle(.menu)`）と Gauge は見つかりません。見つからない部品は画素で比べるので、差として報告されます。
- iOS では高さか幅が 8192 画素を超える描画が真っ白になるため、取得の時点で拒否します。長い画面は分割してください。
- 共有要素のオーバーレイ（`renderInSharedTransitionScopeOverlay`）で描かれる composable は、部品の記録から漏れます。それを含む部品が記録されていない場所の指摘は、座標で示します。
- 影とぼかしは比べません。影なしで描画してください（[使い方](#使い方)を参照）。

## 開発

```sh
jvm/gradlew -p jvm test
TEST_RUNNER_SWIFTUI_VIEW_DEBUG=287 xcodebuild test -scheme TwinshotCapture -destination 'platform=iOS Simulator,name=iPhone 17 Pro'
./examples/run-demo.sh   # Xcode と起動済みのシミュレータ、xcodegen、JDK が必要
```

[CONTRIBUTING.md](CONTRIBUTING.md) と[取得形式](docs/capture-format.md)も参照してください。

## ライセンス

[Apache-2.0](LICENSE)。[`fonts/`](fonts/) のテスト用フォント（Noto Sans Twinshot）は、Noto Sans（[`fonts/source/`](fonts/source/)）を [`fonts/make_test_fonts.py`](fonts/make_test_fonts.py) で改変して名前を変えたもので、[SIL Open Font License](fonts/OFL.txt) に従います。
