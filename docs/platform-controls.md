# OS標準のUIコンポーネント

OSごとに見た目が違うコンポーネントは、位置を同じ種類どうしで比べます。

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

## 例

**スイッチ（`switch`）**

![iOSのToggleとAndroidのSwitchがswitchの範囲になる](images/platform-controls/switch.png)

**チェックボックス、ラジオボタン（`checkbox`、`radio`）**

![Androidのチェックボックスとラジオボタンがそれぞれの範囲になる](images/platform-controls/checkbox.png)

**スライダー、ステッパー（`slider`）**

![iOSのSliderとStepper、AndroidのSliderがsliderの範囲になる](images/platform-controls/slider.png)

**進捗（`progress`）**

![iOSのProgressViewとGauge、AndroidのLinearProgressIndicatorとCircularProgressIndicatorがprogressの範囲になる](images/platform-controls/progress.png)

**選択（`picker`）**

![iOSのセグメント、メニュー形式、日付、色の選択と、Androidのセグメントボタン、露出ドロップダウンがpickerの範囲になる](images/platform-controls/picker.png)

**日付の選択（`picker`）**

![AndroidのDatePicker全体がpickerの範囲になる](images/platform-controls/datepicker.png)

**入力欄（`textfield`）**

![iOSとAndroidの入力欄がtextfieldの範囲になる](images/platform-controls/textfield.png)

**検索欄（`textfield`）**

![iOSは下部の検索欄がtextfield、上部がnavbar、AndroidはSearchBar全体がtextfieldの範囲になる](images/platform-controls/search.png)

**ナビゲーションバー（`navbar`）**

![iOSのナビゲーションバーとAndroidのTopAppBarが、タイトルと編集ボタンを含めてnavbarの範囲になる](images/platform-controls/navbar.png)

**タブバー（`tabbar`）**

![iOSのタブバーとAndroidのNavigationBarがtabbarの範囲になる](images/platform-controls/tabbar.png)

**下部のツールバー（`toolbar`）**

![iOSの下部のツールバーとAndroidのBottomAppBarがtoolbarの範囲になる](images/platform-controls/toolbar.png)

**タブ（`tabs`）**

![AndroidのPrimaryTabRowがtabsの範囲になる](images/platform-controls/tabs.png)

**ページ表示（`pagecontrol`）**

![iOSのページ形式のTabViewのページ表示がpagecontrolの範囲になる](images/platform-controls/pagecontrol.png)

## 画素で比べるもの

ボタン、FAB、チップ、カード、リスト（`List`、`Form`）、アイコンは、アプリの色や形で描くので画素で比べます。

![iOSとAndroidのボタン、FAB、チップ、リスト。文字の範囲だけを青で示している](images/platform-controls/not-excluded.png)

## 比べないもの

### コンポーネントの範囲の画素

スイッチの形やナビゲーションバーの高さは、OSのデザインで決まります。そろえるべきではない違いなので、画素では比べません。代わりに位置を比べるので、コンポーネントがずれた場合や、片側にしかない場合（`control_missing`、`control_extra`）は検出できます。

### コンポーネントの中の文字

バーのタイトルやタブの名前の位置は、OSごとに違います（iOSのタイトルは中央、AndroidのTopAppBarは左寄せ）。文字として比べると、デザインどおりの違いが差分になります。また、片側がOSのバー、もう片側が自前のバーの場合は、`control_missing`と同じ違いが文字の差分としても出ます。

そのため、タイトルの文字列の誤りは検出できません。バーのタイトルなどは、プレビューで確認してください。片側の文字がもう片側のコンポーネントの範囲にある場合は、レポートの注記（`inside a platform control; not compared`）にその文字を出します。
