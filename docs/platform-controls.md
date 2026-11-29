# OS標準のUIコンポーネント

twinshotはOS標準のUIコンポーネントの位置を同じ種類どうしで比べます。

| 種類 | iOS（SwiftUI） | Android（Compose） |
|---|---|---|
| `switch` | `Toggle` | `Switch` |
| `checkbox` | なし | `Checkbox`、`TriStateCheckbox` |
| `radio` | なし | `RadioButton` |
| `slider` | `Slider`、`Stepper` | `Slider` |
| `progress` | `ProgressView`、`Gauge` | `LinearProgressIndicator`、`CircularProgressIndicator` |
| `picker` | `Picker`（セグメント、ホイール、メニュー形式）、`DatePicker`、`ColorPicker` | ドロップダウンメニュー（`ExposedDropdownMenuBox`）、セグメントボタンの行、`DatePicker`、`DateRangePicker`、`TimePicker` |
| `textfield` | `TextField`、`SecureField`、`TextEditor`、検索欄（`.searchable`） | `TextField`、`OutlinedTextField`、`BasicTextField`、`SearchBar`、`DockedSearchBar` |
| `navbar` | ナビゲーションバー（タイトル、ツールバーの項目を含む） | `TopAppBar`、`CenterAlignedTopAppBar`、`MediumTopAppBar`、`LargeTopAppBar` |
| `tabbar` | `TabView`のタブバー | `NavigationBar`、`NavigationRail` |
| `toolbar` | 下部のツールバー（`.bottomBar`） | `BottomAppBar` |
| `tabs` | なし | `TabRow`、`ScrollableTabRow`、`PrimaryTabRow`、`SecondaryTabRow`、`PrimaryScrollableTabRow`、`SecondaryScrollableTabRow` |
| `pagecontrol` | ページ形式の`TabView`のページ表示 | なし |

## コンポーネントの範囲の例

- スイッチ（`switch`）

  ![iOSのToggleとAndroidのSwitchがswitchの範囲になる](images/platform-controls/switch.png)

- チェックボックス、ラジオボタン（`checkbox`、`radio`）

  ![Androidのチェックボックスとラジオボタンがそれぞれの範囲になる](images/platform-controls/checkbox.png)

- スライダー、ステッパー（`slider`）

  ![iOSのSliderとStepper、AndroidのSliderがsliderの範囲になる](images/platform-controls/slider.png)

- 進捗（`progress`）

  ![iOSのProgressViewとGauge、AndroidのLinearProgressIndicatorとCircularProgressIndicatorがprogressの範囲になる](images/platform-controls/progress.png)

- 選択（`picker`）

  ![iOSのセグメント、メニュー形式、日付、色の選択と、Androidのセグメントボタン、ドロップダウンメニュー（ExposedDropdownMenuBox）がpickerの範囲になる](images/platform-controls/picker.png)

- 日付の選択（`picker`）

  ![AndroidのDatePicker全体がpickerの範囲になる](images/platform-controls/datepicker.png)

- 入力欄（`textfield`）

  ![iOSとAndroidの入力欄がtextfieldの範囲になる](images/platform-controls/textfield.png)

- 検索欄（`textfield`）

  ![iOSは下部の検索欄がtextfield、上部がnavbar、AndroidはSearchBar全体がtextfieldの範囲になる](images/platform-controls/search.png)

- ナビゲーションバー（`navbar`）

  ![iOSのナビゲーションバーとAndroidのTopAppBarが、タイトルと編集ボタンを含めてnavbarの範囲になる](images/platform-controls/navbar.png)

- タブバー（`tabbar`）

  ![iOSのタブバーとAndroidのNavigationBarがtabbarの範囲になる](images/platform-controls/tabbar.png)

- 下部のツールバー（`toolbar`）

  ![iOSの下部のツールバーとAndroidのBottomAppBarがtoolbarの範囲になる](images/platform-controls/toolbar.png)

- タブ（`tabs`）

  ![AndroidのPrimaryTabRowがtabsの範囲になる](images/platform-controls/tabs.png)

- ページ表示（`pagecontrol`）

  ![iOSのページ形式のTabViewのページ表示がpagecontrolの範囲になる](images/platform-controls/pagecontrol.png)

## 画素で比べるもの

ボタン、フローティングアクションボタン（FAB）、チップ、カード、リスト（`List`、`Form`）、アイコンは、アプリ側で色や形を決めるため、画素で比べます。

![iOSとAndroidのボタン、FAB、チップ、リスト。文字の範囲だけを青で示している](images/platform-controls/not-excluded.png)

## 比べないもの

### コンポーネントの見た目

スイッチの形やバーの高さはOSのデザインで決まります。そろえる必要のない違いなので、画素では比べません。

### コンポーネントの中の文字

twinshotはコンポーネント内の文字をコンポーネントの一部として扱い、文字列を自動比較の対象から外します。バーのタイトルやボタンの文言、タブやセグメントの名前、入力欄の文字、日付の表示などはプレビューで見比べてください。

キャプチャに記録された文字の中心がどちらかの画面のコンポーネントの範囲に入ると、レポートにその文字を `inside a platform control; not compared` と注記します。
