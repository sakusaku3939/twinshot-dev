# OS標準のUIコンポーネント

OSごとに見た目が違うコンポーネントは、画素では比べず、位置だけを同じ種類どうしで比べます。中の文字（バーのタイトルなど）も検査しません。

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

ボタン、FAB、チップ、カード、リスト（`List`、`Form`）、アイコンは、アプリの色や形で描くので画素で比べます。

## 例

オレンジの枠が除外する範囲、青が文字です（レポートの画面画像と同じ色）。

![iOSのナビゲーションバーとAndroidのTopAppBar。タイトルと編集ボタンも範囲に含まれる](images/platform-controls/navbar.png)

![iOSのセグメント、メニュー形式、日付、色の選択と、Androidのセグメントボタン、露出ドロップダウンがpickerになる](images/platform-controls/picker.png)

![除外しないもの。iOSとAndroidのボタン、FAB、チップ、リストには枠がなく、文字だけが青い](images/platform-controls/not-excluded.png)
