# OS標準のUIコンポーネント

- OS標準のUIコンポーネントは、同じ種類どうしで位置を比べます。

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

- スイッチ（`switch`）

  ![iOSのToggleとAndroidのSwitchがswitchの範囲になる](images/platform-controls/switch.png)

- チェックボックス、ラジオボタン（`checkbox`、`radio`）

  ![Androidのチェックボックスとラジオボタンがそれぞれの範囲になる](images/platform-controls/checkbox.png)

- スライダー、ステッパー（`slider`）

  ![iOSのSliderとStepper、AndroidのSliderがsliderの範囲になる](images/platform-controls/slider.png)

- 進捗（`progress`）

  ![iOSのProgressViewとGauge、AndroidのLinearProgressIndicatorとCircularProgressIndicatorがprogressの範囲になる](images/platform-controls/progress.png)

- 選択（`picker`）

  ![iOSのセグメント、メニュー形式、日付、色の選択と、Androidのセグメントボタン、露出ドロップダウンがpickerの範囲になる](images/platform-controls/picker.png)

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

- ボタン、FAB、チップ、カード、リスト（`List`、`Form`）、アイコンは、アプリ側で色や形を決めるため、画素で比べます。

![iOSとAndroidのボタン、FAB、チップ、リスト。文字の範囲だけを青で示している](images/platform-controls/not-excluded.png)

## 比べないもの

- コンポーネントの範囲の画素
  - スイッチの形やナビゲーションバーの高さはOSのデザインに従うため、画素の比較から外します。
  - 位置の比較で、コンポーネントのずれを検出します。
  - 片側にだけあるコンポーネントは、`control_missing`または`control_extra`として報告します。

- コンポーネントの中の文字
  - バーのタイトルやタブ名は、OSごとの配置の違いを差分として扱わないよう、文字の比較から外します。
  - 片側がOS標準のバー、もう片側が自作のバーの場合も、コンポーネントの差分と文字の差分が重複するのを防ぎます。
  - タイトルなどの文字列の誤りは検出できないため、プレビューで確認してください。
  - 片側の文字がもう片側のコンポーネントの範囲にある場合は、その文字をレポートの注記（`inside a platform control; not compared`）に表示します。
