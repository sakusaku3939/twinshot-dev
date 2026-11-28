# OS標準のUIコンポーネント

twinshotは、OS標準のUIコンポーネントを探して、画素の比較から外します。OSごとに見た目が違って当然の部分だからです。外したコンポーネントは、位置だけを同じ種類どうしで比べ、片側にしかない場合は`control_missing`または`control_extra`として報告します。

コンポーネントの中にある文字（ナビゲーションバーのタイトルなど）は、そのコンポーネントの一部として扱い、文字としては検査しません。

## 対象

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

## 探し方

- **iOS**：SwiftUIが描画に使うUIKitのクラス（`UISwitch`、`UINavigationBar`、`UITabBar`など）で探します。下部のツールバーは、ツールバーが画面に加える下側のセーフエリアの範囲です。`Gauge`はSwiftUIが自分で描くので、view-debugツリーで探します。
- **Android**：ロールや状態を持つコンポーネント（スイッチ、チェックボックス、スライダー、入力欄など）は、セマンティクス情報で探します。バー、タブ、セグメントボタン、日付と時刻の選択、検索バーは、Layout Inspectorが使うcompositionの情報で、Material 3のパッケージの関数の呼び出しを探します。アプリが同じ名前の関数を作っても、コンポーネントとしては扱いません。

## 除外する範囲の例

実際のキャプチャ（幅402pt）に、比較から外す範囲を重ねています。色はレポートの画面画像と同じです。

- **オレンジの枠**：OS標準のUIコンポーネント。枠の左上（小さいものは枠の上）に種類を示します。
- **青**：文字。画素では比べず、文字列、大きさ、位置、色、行数を別に検査します。

### スイッチ（`switch`）

![iOSのToggleとAndroidのSwitchに、switchの範囲が重なっている](images/platform-controls/switch.png)

### チェックボックス、ラジオボタン（`checkbox`、`radio`）

![Androidのチェックボックスとラジオボタン。iOSには該当するものがない](images/platform-controls/checkbox.png)

### スライダー、ステッパー（`slider`）

![iOSのSliderとStepper、AndroidのSlider](images/platform-controls/slider.png)

### 進捗（`progress`）

![iOSのProgressView（棒と回転）とGauge、AndroidのLinearProgressIndicatorとCircularProgressIndicator](images/platform-controls/progress.png)

### 選択（`picker`）

![iOSのセグメント、メニュー形式、日付、色の選択。Androidのセグメントボタンと露出ドロップダウン](images/platform-controls/picker.png)

### 日付の選択（`picker`）

iOSの`DatePicker`は、上の「選択」の例にあります。

![AndroidのDatePicker全体がpickerの範囲になる。iOSの日付の選択は「選択」の例にある](images/platform-controls/datepicker.png)

### 入力欄（`textfield`）

![iOSとAndroidの入力欄](images/platform-controls/textfield.png)

### 検索欄（`textfield`）

![iOSでは下部の検索欄がtextfield、上部がnavbar。AndroidではSearchBar全体がtextfield](images/platform-controls/search.png)

### ナビゲーションバー（`navbar`）

![iOSのナビゲーションバーとAndroidのTopAppBar。タイトルと編集ボタンも範囲に含まれる](images/platform-controls/navbar.png)

### タブバー（`tabbar`）

![iOSのタブバーとAndroidのNavigationBar](images/platform-controls/tabbar.png)

### 下部のツールバー（`toolbar`）

![iOSの下部のツールバーとAndroidのBottomAppBar](images/platform-controls/toolbar.png)

### タブ（`tabs`）

![AndroidのPrimaryTabRow。iOSには該当するものがない](images/platform-controls/tabs.png)

### ページ表示（`pagecontrol`）

![iOSのページ形式のTabViewのページ表示。Androidには該当するものがない](images/platform-controls/pagecontrol.png)

## 除外しないもの

次のものはアプリの色や形で描かれ、両OSで同じ見た目にできるので、画素で比べます。

- ボタン（`Button`、`FloatingActionButton`、アイコンボタンなど）、チップ、カード
- リストと表（SwiftUIの`List`、`Form`）。行の中身はアプリのものなので、背景や区切り線も含めて比べます。
- アイコンと画像（SF SymbolsとMaterial Iconsの違いも差分になります）

![iOSとAndroidのボタン、FAB、チップ、リスト。どれにもオレンジの枠がなく、文字だけが青い](images/platform-controls/not-excluded.png)
