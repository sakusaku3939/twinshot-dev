# 比較の仕組み

画面全体を画素で比較し、文字とOS標準のUIコンポーネントは別に検査します。

![左から基準、比較対象、異なる画素。文字の範囲は青、差分は赤枠で示す（JetsnackのSnackDetail画面）](images/report-screen.png)

1. **描画**：両側を同じ論理サイズ、3倍の解像度で、端末を使わずに描画します。共通のテスト用フォントを使うので、文字は同じ幅になります。このフォントは、3倍のとき行の高さがちょうど整数の画素になるよう調整してあります。
2. **文字とUIコンポーネントの読み取り**：AndroidはComposeのセマンティクス情報から、iOSはSwiftUIの内部のview-debugツリーから、文字の枠と文字列を読みます。OS標準のUIコンポーネントの探し方は、[OS標準のUIコンポーネント](#os標準のuiコンポーネント)を参照してください。
3. **除外**：両側の文字とOS標準のUIコンポーネントの範囲を、両方の画像で比較から外します。どちらかの側のOS標準のUIコンポーネントの中にある文字（ナビゲーションバーのタイトルなど）は、そのコンポーネントの一部として扱い、文字としては検査しません。
4. **画素の比較**：相手の画像の1dp以内にある色の範囲から、ΔEで`color_delta_e`より大きく外れた画素を「異なる」とします。アンチエイリアスの縁は範囲に収まりますが、色の変更、1dpの線、動いた図形は収まりません。
5. **画素の差分の検出**：異なる画素がつながった領域の面積が`min_cluster_area`に達するか、小さな図形の5%以上を覆うと、差分として報告します。
6. **行の位置合わせ**：差分を検出した場合は、余白の行だけを読み飛ばして行の位置を合わせ、もう一度比べます。余白の過不足は、1件の`spacing`として報告します。位置合わせは差分の原因を調べるための処理で、検出した差分は残ります。
7. **説明**：近くの差分を1件にまとめ、座標、両側の色、コンポーネント名を添えます。ずらすと一致する場合はずれ量を、図形の大きさが違う場合は両側の大きさを添えます。文字とOS標準のUIコンポーネントは、位置、大きさ、色、文字列などを別に検査します。

## OS標準のUIコンポーネント

次のコンポーネントを探して、比較から外します。位置は、同じ種類どうしで比べます。

| 種類 | iOS（SwiftUI） | Android（Compose） |
|---|---|---|
| `switch` | `Toggle` | `Switch` |
| `checkbox` | なし | `Checkbox`、`TriStateCheckbox` |
| `radio` | なし | `RadioButton` |
| `slider` | `Slider`、`Stepper` | `Slider` |
| `progress` | `ProgressView`、`Gauge` | `LinearProgressIndicator`、`CircularProgressIndicator` |
| `picker` | `Picker`（セグメント、ホイール、メニュー形式）、`DatePicker`、`ColorPicker` | 露出ドロップダウン（`ExposedDropdownMenuBox`）、セグメントボタンの行、`DatePicker`、`DateRangePicker`、`TimePicker` |
| `textfield` | `TextField`、`SecureField`、`TextEditor`、検索欄（`.searchable`） | `TextField`、`OutlinedTextField`、`BasicTextField`、`SearchBar`、`DockedSearchBar` |
| `navbar` | ナビゲーションバー（タイトル、ツールバーの項目を含む） | `TopAppBar`、`CenterAlignedTopAppBar`、`MediumTopAppBar`、`LargeTopAppBar` |
| `tabbar` | `TabView`のタブバー | `NavigationBar`、`NavigationRail` |
| `toolbar` | 下部のツールバー（`.bottomBar`） | `BottomAppBar` |
| `tabs` | なし | `TabRow`、`ScrollableTabRow`、`PrimaryTabRow`、`SecondaryTabRow`、`PrimaryScrollableTabRow`、`SecondaryScrollableTabRow` |
| `pagecontrol` | ページ形式の`TabView`のページ表示 | なし |

- **iOS**：SwiftUIが描画に使うUIKitのクラス（`UISwitch`、`UINavigationBar`、`UITabBar`など）で探します。下部のツールバーは、ツールバーが画面に加える下側のセーフエリアの範囲です。`Gauge`はSwiftUIが自分で描くので、view-debugツリーで探します。
- **Android**：ロールや状態を持つコンポーネント（スイッチ、チェックボックス、スライダー、入力欄など）は、セマンティクス情報で探します。バー、タブ、セグメントボタン、日付と時刻の選択、検索バーは、Layout Inspectorが使うcompositionの情報で、Material 3のパッケージの関数の呼び出しを探します。アプリが同じ名前の関数を作っても、コンポーネントとしては扱いません。

次のものはアプリの色や形で描かれ、両OSで同じ見た目にできるので、画素で比べます。

- ボタン（`Button`、`FloatingActionButton`、アイコンボタンなど）、チップ、カード
- リストと表（SwiftUIの`List`、`Form`）。行の中身はアプリのものなので、背景や区切り線も含めて比べます。
- アイコンと画像（SF SymbolsとMaterial Iconsの違いも差分になります）

## 差分の種類

| 種類 | 意味 |
|---|---|
| `pixels` | 画素の差。両側の色、ずれ量（`moved`）、図形の大きさ（`shape`）を添える |
| `spacing` | 縦の余白の差が1dpを超える（`shift`）、または小さなずれが積み重なった（`gradual`） |
| `text_missing` / `text_extra` | 文字が片側にしか描かれていない |
| `text_size` / `text_position` | 文字の大きさ、位置が違う |
| `text_color` / `text_lines` | 文字の色、行数が違う |
| `text_content` | 文字列が違う（`expected`、`actual`） |
| `control_missing` / `control_extra` / `control_position` | OS標準のUIコンポーネントが片側にしかない、または位置が違う |
| `canvas` | 描画の大きさが違う |
