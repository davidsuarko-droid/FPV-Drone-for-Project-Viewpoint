# Чеклист функций

Что в моде есть, что из этого DVD видел в игре и что осталось сделать.

**В игре:** ✅ работает, DVD подтвердил (дата и сборка) · ⚠️ работает, но не нравится ·
🔧 было сломано, починено, в игре не проверено · ❔ в игре не проверено ни разу · ❌ сломано.
✅ ставится только со слов DVD. Тест в сборке его не заменяет.

**Как этим пользоваться.** DVD пишет номер: «С3 ок» или «С3 ломается, дрон падает сквозь пол».
Сборка читает этот файл (`tools/checklist.py`): падает, если пропал тест или код, который здесь
назван, и пишет, какие строки затронуты правкой и какие ✅ пора перепроверить, потому что их код
с тех пор изменился. Новая функция — новая строка в том же коммите.

В последней колонке: `Файл#функция` — за чем следит сборка, «кавычки» — проверка в тестах.

## Полёт

| № | Что должно быть | В игре | Следит |
|---|---|---|---|
| П1 | Летает приятно: вес, отклик, инерция, как 5" | 🔧 27.11: рейты по умолчанию как у DVD — 700/700/600, центр 180, expo 0.40 (на странице сохранённые значения остаются) | `Quad.java#sub` «holds height within 1.5 m» «full tilt still reaches» |
| П2 | Стики: вправо — правый бок вниз, от себя — нос вниз; полный стик даёт свой rate | ✅ 23.11 `cf39ffd` | `Quad.java#rateFor` `Radio.java#axis` «right roll stick puts the right side down» «roll rate reaches the setting» |
| П3 | Сальто и бочка доводятся, картинка у вертикали не рвётся | ✅ 23.11 `cf39ffd` | `Quad.java#updatePose` «crossing it, the view creeps round» |
| П4 | Arm тумблером, один щелчок — одно включение; выключил — моторы стоят сразу | ✅ 25.11 `d79115b` | `Drone.java#arm` `Drone.java#setArmed` `Drone.java#sticks` «no current the frame after a disarm» |
| П5 | Arm газом вниз, полсекунды, если тумблера нет | 🔧 | `Drone.java#armOnThrottleDown` |
| П6 | Режимы acro и angle тумблером (3D убран со страницы настроек); angle сам выравнивается | 🔧 08.12: у 5" наклон в angle слабый (DVD, RadioMaster) — предел 55° → 70° | `Drone.java#modeSwitch` «and levels off when the stick is let go» «a button never asks for 3D» |
| П7 | Моторы по отдельности: при roll вправо работает левая пара | ✅ 25.11 `d79115b` | `Quad.java#sub` «rolling right, the left pair works harder» |
| П8 | Ветер сносит, направление из игры; в помещении ветра нет; в песочнице сервера «Ветер на дрон»: реалистичный (по умолчанию), слабый, без ветра | 🔧 09.12: по умолчанию 0.2 от погоды (было 0.4), не больше 5 м/с; ползунок windScale в настройках; песочница | `Drone.java#applyWind` `VFPV_OSD.lua#pushWind` «a drone left alone drifts with the wind» `VFPV_OSD.lua#serverRules` «the server's sandbox: no wind and a weak drain» |
| П9 | У земли подпирает, при быстром снижении трясёт | 🔧 08.12: тряска теперь от своего потока (VRS): падение на нуле газа чистое, газ на выходе из пике — трясёт и проседает, уход вперёд лечит; дрожь мельче и чаще; подпор земли по размеру винта (вуп — 5 см) (было ✅ 27.11 `62fe9e3`) | «ground effect holds it up near the floor» «propwash shakes it on a fast drop» |
| П10 | Кувырок о землю: один за касание, потом можно взлететь | ✅ 27.11 `62fe9e3` | `Quad.java#strike` `Quad.java#touch` `Quad.java#settle` «and half a second later the sticks have it again» |
| П11 | Без пульта — лёгкий полёт: W S вперёд-назад, A D вбок, Space вверх, Ctrl вниз, мышь или стрелки поворачивают; отпустил всё — тормозит и висит; на земле стоит и не подпрыгивает, а W/A/S/D сами поднимают его на полметра; персонаж при этом не ходит; Arm сам, без F9; клавиши переназначаются в настройках игры (FPV Forward…), внизу экрана подсказка с ними; мышь поворачивает плавно, ровно настолько, насколько двинута, без ступеней | 🔧 09.12 мышь без ступеней | `Assist.java#fly` `VFPV_OSD.lua#keyboardSticks` `VFPV_OSD.lua#mouseYaw` «W held four seconds» «let go it stops sideways too» «W is ahead, Space is up» «on the keys W alone takes a whoop off the ground» «flying on the keyboard the character does not walk» «the mouse turns it as far as it moved» |
| П12 | Огонь с клавиатуры: левая кнопка мыши или F — Drop отпускает груз одним нажатием, у Kamikaze взводит и снимает обратно; персонаж при этом не бьёт и не включает фонарик | ❔ | `Drone.java#fire` `VFPV_OSD.lua#keyboardSticks` «a click fires once» «a Drop: one press lets it go» «a Kamikaze: one press makes it live» |
| П13 | Свой воздух (DVD: «режет воздух и создаёт линию… можем врезаться в свой же воздух»): повисел и опустился на место, где висел, — проседает и трясёт; пролёт назад через свою «линию» (разворот, сплит-S, луп) — короткий провал и толчки; на ветру след сносит и он быстрее рассеивается; под потолком в доме подсасывает вверх, надо сбрасывать газ | 🔧 08.12: новое — клубы следа, VRS по оси тяги, потолок | `Quad.java#wake` `Quad.java#inducedV` `Quad.java#rotorR` `Drone.java#world` «punching out of a 6 m/s drop rings it» «and in the ring it sags» «dropped into the air it left, it loses lift» «a ceiling close above pulls it up» «the floor 10 cm under holds up a five inch» |

## Столкновения

| № | Что должно быть | В игре | Следит |
|---|---|---|---|
| С1 | Сквозь стену не пройти, ни носом, ни боком, ни спиной | 🔧 | `Drone.java#walls` `Drone.java#pushAt` `VFPV_OSD.lua#edgeFacts` `WorldRules.java#edge` «two squares west is caught when it is crossed» «a 4.5 cm Tinywhoop keeps its camera out of the wall» |
| С2 | Открытое и выбитое окно — проём, на любом этаже | ✅ 27.11 `62fe9e3` | `VFPV_OSD.lua#edgeFacts` `WorldRules.java#edge` «broken glass opens the hole» «a smashed window is an opening» |
| С3 | Стекло на скорости бьётся с первого раза, и именно то, в которое влетел | ✅ 27.11 `62fe9e3` | `Drone.java#hitSolid` `Drone.java#smash` `Drone.java#takeSmashed` «two panes flown through in one frame» «a pane taken tail first counts the same» |
| С4 | Медленно в стекло — обычный удар | ✅ 21.11 `4d66182` | `Drone.java#intoSpeed` «a pane stops the drone like a wall does» |
| С5 | Под подоконником и над окном — стена | ✅ 22.11 `4900340` | `WorldRules.java#edge` «but not the wall under it - that was the bug» |
| С6 | Пол держит: не падает сквозь этаж | 🔧 | `VFPV_OSD.lua#pushLevels` `Drone.java#floorUnder` `Drone.java#world` «a slab that appears under the drone is there at once» |
| С7 | Потолок и крыша держат снизу; навес и крыльцо (клетка «на улице» под черепицей) — тоже, на полном газу не пролетает; сверху на навес можно сесть | 🔧 09.12 навес | `Drone.java#world` `VFPV_OSD.lua#pushLevels` `VFPV_OSD.lua#roofTile` «a roof tile over a square the game calls outside is still a roof» «under a carport's roof there is a ceiling» |
| С8 | Лестница вверх: пролёт за пролётом, без зависания, толчка и невидимой стены; с нижнего пролёта на полном газу сквозь потолок следующего этажа не проходит | 🔧 11.12 потолок над лестницей под крышей (ceilings_ в B42) | `VFPV_OSD.lua#rampSurface` `VFPV_OSD.lua#isLanding` `VFPV_OSD.lua#pushLevels` `VFPV_OSD.lua#roofTile` «the top of a flight is not a wall» «and so is B42's ceiling under one» |
| С9 | Лестница вниз и место под лестницей | 🔧 | `VFPV_OSD.lua#rampSurface` «the side of a staircase is a wall at any height» |
| С10 | Проём между этажами и балкон: можно упасть вниз | 🔧 | `VFPV_OSD.lua#pushLevels` `Drone.java#floorUnder` |
| С11 | Под столом и стулом пролететь, на них сесть, о край и спинку удариться; кровать — не стол: сбоку удар, сверху сесть (08.12) | 🔧 08.12 кровать сбоку | `VFPV_OSD.lua#furnitureAt` `WorldRules.java#chair` `WorldRules.java#squareBlocks` «standing on a table it is not pushed off it» «under a chair there is room» `VFPV_OSD.lua#onLegs` `VFPV_OSD.lua#squareTop` «a bed is as low as a table» «a table stands on legs and a bed does not» «a bed's below nought» |
| С12 | Забор перелетается сверху, дерево и шкаф — нет | ❔ | `WorldRules.java#squareBlocks` «and not one flying over it» «a tree is solid all the way up» |
| С13 | Закрытая дверь — стена, открытая — проход | ✅ 27.11 `62fe9e3` | `WorldRules.java#edge` «a shut door is a wall» |
| С14 | Лёжа на полу, камера не видит под текстурами | ⚠️ 06.12 `a7b14e0`: бывает, но редко и не мешает — не к релизу (DVD) | `Drone.java#pose` |
| С15 | Снег мягкий: проваливается, не разбивается; с Deep Snow — по его глубине, со следом | ❔ | `Snow.java` `VFPV_OSD.lua#pushSnow` `VFPV_OSD.lua#snowAt` «dropped from a height it goes in» «Deep Snow says how deep» |
| С16 | Стекло бьёт удар, масса на скорость: 5" с 28 км/ч, Lifter легче, Tinywhoop отскакивает | ❔ | `Drone.java#breaksGlass` «a Tinywhoop bounces off even at 100» «the Lifter goes through at 15» |
| С17 | Машины: в стоящую врезаешься как в стену (тихо — скребёт, с 15 км/ч — авария), на крышу можно сесть и ехать; едущая машина сбивает дрон и отбрасывает; так же с машинами из модов (по их физической коробке из скрипта) | ❔ | `Drone.java#carHits` `Drone.java#carPush` `VFPV_OSD.lua#carFacts` «and a mod's car by the box it really collides with» «drifting into a parked car is a scrape» «a car driven into it knocks it down and throws it on» «a car is told to the flight model as a box turned by its nose» |
| С18 | С модом «6282 3D models for Viewpoint» дрон бьётся о то, что нарисовано, а не о клетку: пролетает под столом и между стойками перил; баскетбольное кольцо, столбы, строительные перила — твёрдые по модели, хоть игра их и пропускает (ковры, кусты, кровь на стенах — нет); о стойку, перекладину, ножку и край столешницы — удар; на столешницу и перила садится; стены, двери, окна, лестницы и деревья — по-старому; без мода ничего не меняется | ❔ | `Meshes.java` `Drone.java#meshFacts` `Drone.java#meshLevels` `Drone.java#ruleOnWhatWasSeen` `VFPV_OSD.lua#meshSquare` `VFPV_OSD.lua#meshRolesOf` `VFPV_OSD.lua#meshesOn` «between the posts flies» «into the post is a hit, as a wall is» «a gap between the railing bars is open at bar height» «under a table top is a ceiling» «and from above it is a floor» «corners where Viewpoint draws them» «the sensor says what blocks and what the pack draws» «a window on the line is never opened by a shape» |
| С19 | Прижатый к стене под углом дрон скользит вдоль неё и не залипает в стенах и углах; сильный удар всё так же гасит скорость | 🔧 09.12 | `Drone.java#hitSolid` «pressed into a wall it slides along it» «a hard hit still loses the way along it» |
| С20 | Посадка на стол или шкаф с газом вниз: дрон заваливается плашмя, как падающая вещь (медленно в начале, быстро в конце), камеру не «выпрямляет рукой» и не дёргает | 🔧 09.12 | `Quad.java#settle` «it falls flat rather than being swung level» |
| С21 | Над крышей гаража и дома нет невидимой стены: торцевой треугольник крыши (фронтон) дрон не держит, настоящая стена на той же линии держит | 🔧 11.12 | `VFPV_OSD.lua#gableOnly` `VFPV_OSD.lua#edgeFacts` «a gable over a roof is not a wall» |

## Батарея и погода

| № | Что должно быть | В игре | Следит |
|---|---|---|---|
| Б1 | Садится по-честному, под газом проседает и отходит | ✅ 23.11 `8b06715` | `Quad.java#restingCell` `Quad.java#sub` «a punch pulls the pack down» «so the pack lasts 4..8.5 minutes» |
| Б2 | Осталось лететь: время не копится, когда дрон стоит; не пропадает с экрана; батарея с прошлого полёта считает только этот полёт | 🔧 08.12: показывало «0:14» и пропадало | `VFPV_OSD.lua#minutesLeft` `VFPV_OSD.lua#forgetLastFlight` «time left stays on» |
| Б3 | Пустая не даёт лететь | ❔ | «at nought per cent, full throttle will not hold it up» |
| Б4 | Мороз виден: меньше ёмкость, сильнее просадка | 🔧 | `Quad.java#sub` «a frozen pack holds far less» |
| Б5 | Дождь мочит моторы, мокрый мотор иногда встаёт и роняет угол; в песочнице «Дождь в моторах»: реалистично (резко, примерно раз в секунду), слабо (раз в 2–3 секунды, мягче), выключено | 🔧 09.12 песочница | `Quad.java#sub` `VFPV_OSD.lua#pushWind` «soaked, a motor stops now and then» «with the server's rain in the motors off» «and mild, it misses less than realistic» |
| Б6 | Под крышей не мокнет, в полёте сохнет за полторы минуты | 🔧 | `Quad.java#sub` `VFPV_OSD.lua#pushWind` «flown under a roof it blows itself dry» |
| Б7 | Моторы греются, на пределе теряют тягу | ❔ | `Quad.java#hottestMotor` «the motors do not run away in temperature» |
| Б8 | Огонь рядом быстро греет моторы и батарею, тяга падает; отлетел — остыл | ❔ | `VFPV_OSD.lua#fireAt` `Quad.java#sub` «eight seconds in a fire» «fire is felt in it» |
| Б9 | Тяга держится до конца пака (компенсация просадки), падает около 3 В на банку | ❔ | `Quad.java#compensated` «a quarter left, the full pack's hover still holds height» «on a good pack the hover holds to the end» |
| Б10 | Tinywhoop (Tablas, PillBody) на 1S 300 мА·ч, 30 г: около 44 км/ч в Angle (с 09.12, было 30), тяги хватает с запасом, 4–5 минут на полгаза; на полном газу банка проседает до ~3,4 В, но моторы не отключаются | 🔧 09.12 сильнее | `VFPV_Debug.lua` «a 1S punch sags it under 3.8 V» «but not into the cut at 3.1» |
| Б11 | Лёгкие дроны (Tinywhoop, Cinewhoop) не «вязнут»: сопротивление винтов пропорционально весу — Whoop около 30 км/ч в Angle с пульта, около 15 с клавиатуры; 5" как был; Lifter/Delivery 7" те же ~53 км/ч | ❔ | `Quad.java#step` `VFPV_Debug.lua` «and away at a whoop's pace» |
| Б12 | Песочница сервера «Расход батареи»: реалистичный (по умолчанию), слабый — хватает вдвое дольше, сильный — садится в полтора раза быстрее | 🔧 09.12 | `Quad.java#step` «the server's battery drain» |

## Связь

| № | Что должно быть | В игре | Следит |
|---|---|---|---|
| Р1 | Считается от персонажа, падает с расстоянием и стенами | ✅ 21.11 `bbb0047` | `Drone.java#world` `VFPV_OSD.lua#pushLinkPath` |
| Р2 | В доме можно летать: помехи есть, связь держится | 🔧 | `Drone.java#world` `VFPV_OSD.lua#pushLinkPath` |
| Р3 | Связь кончается раньше, чем мир | ❔ | `VFPV_OSD.lua#worldAhead` |

## Экран очков

| № | Что должно быть | В игре | Следит |
|---|---|---|---|
| О1 | Раскладка: углы 4:3, знаки угла, FOV, градусы, ветер | ✅ 23.11 `a55aadf` | `VFPV_OSD.lua#render` `VFPV_OSD.lua#aiming` «the goggles draw a frame outside the game» |
| О2 | Кружки моторов, проценты внутри | ✅ 25.11 `d79115b` | `VFPV_OSD.lua#motors` `VFPV_OSD.lua#dial` |
| О3 | Батарея: заполняется зарядом, мигает пустая | 🔧 27.11: при 3.72 В и 9 с до конца не мигала; теперь мигает с 3.5 В на банку | `VFPV_OSD.lua#battery` `VFPV_OSD.lua#bar` |
| О4 | Стрелка домой показывает на пилота: вверх, когда камера смотрит на него, по курсу, без высоты | 🔧 08.12: была по картинке, внизу при взгляде на пилота | `VFPV_OSD.lua#homeArrow` `Quad.java#headingBearing` «facing the pilot is up» «facing them from high above is still up» |
| О5 | Ветер: стрелка одна, сила числом | 🔧 | `VFPV_OSD.lua#pushWind` |
| О6 | Аналоговая картинка: вид шейдера игрока почти не меняется; при хорошей связи картинка слегка мягкая, как у аналоговой камеры, лёгкая развёртка, сверху вниз раз в несколько секунд проходит мягкая полоса помехи, от моторов тонкие линии плывут вниз (сильнее на газу), зерно в темноте тянется вдоль строк, точек нет, мягкий цвет; слабее связь — щелчки по строкам, цветные пятна, строки сбиваются, картинка уходит в ч/б, снег, кадр рвётся и катится; свет в кадре светится и чуть засвечивает, из темноты на свет — пересвет и привыкание; ползунок film = 0 — картинка как есть | 🔧 08.12: переделано по референсам, внутри прохода линзы, у которого есть сама картинка (DVD: прежний шум не нравился, 21.11 `d5fad2e`) | `Fisheye.java#draw` `Drone.java#motorLoad` `Fisheye.java#meterRead` `Exposure.java#meter` `Exposure.java#step` `Film.java#attach` «a white snowfield is not a light» «out of the dark into daylight the picture is blown at first» «and settles back to the picture as drawn» «opening up is slower than closing down» «a light in the frame floods it within a tenth of a second» |
| О7 | Fisheye слабый, настраивается | 🔧 | `Fisheye.java` «without a fisheye 90 across is 59 high» |
| О8 | Мышь не двигает дрон и не показывает курсор | 🔧 | `Drone.java#pose` `VFPV_OSD.lua#isMouseOver` |
| О9 | Наклон камеры колесом или клавишами | ❔ | `Drone.java#tiltFromKnob` `VFPV_OSD.lua#cameraKeys` «a 25 degree camera looks 25 degrees up» |
| О10 | Своё меню игры и OSD не мешают друг другу, ошибок нет | 🔧 | `VFPV_OSD.lua#onTick` «nothing the mod guarded with pcall actually failed» |
| О11 | Над режимом название груза: белое, когда висит, красное, когда активно; без секунд (только BURNS у горящего) | 🔧 | `VFPV_OSD.lua#render` «the Payload over the mode, white hung and red live, and no seconds» «and none of it is written across the line below» |
| О12 | Посередине экрана, под перекрестием, нет пустой полоски | 🔧 27.11: это была шкала действия «пилотирую» — у бесконечного действия она пустая | `VFPV_Wear.lua#new` |
| О13 | Наклон камеры и FOV запоминаются для каждого вида дрона отдельно: Tinywhoop, 5", Delivery 7". Поставил 35 на 5" — следующий 5" взлетает с 35, даже новый | ❔ | `VFPV_Thing.lua#restoreCamera` «each kind of drone keeps its own camera» |
| О14 | Взлёт: положил дрон, взял пульт, надел очки — анимация видна, интерфейса дрона на персонаже нет; очки надеты — сразу камера дрона, подлаг переключения закрыт шумом (не дольше 3 секунд), картинка проявляется меньше чем за полсекунду; из рюкзака так же, как с пола: дрон сначала виден на полу со стороны, линза и винты перед камерой — только когда картинка уже с дрона | 🔧 08.12: из рюкзака сначала менялась линза, потом винты в голове, потом дрон на полу (DVD); 05.12: сначала персонаж от третьего лица со всем интерфейсом, потом подлаг, потом дрон (DVD) | `Drone.java#seeing` `Airframe.java#draw` `Fisheye.java#draw` «goggles still up: not the drone's picture» «the bench's view from outside reads the numbers but is not through the lens» «through the lens only with the goggles down, the view first person and the camera ours» `VFPV_OSD.lua#render` `VFPV_OSD.lua#static` `VFPV_Wear.lua#letGo` `Drone.java#telemetry` «goggles going on: nothing drawn» «the picture waits for the goggles» |
| О15 | С модом Viewpoint Immersive Camera Motion (Bodycam) в очках камера только дрона: мышь не кренит картинку, шаги персонажа её не качают, камера не опущена «на грудь», второй линзы нет; очки сняты — Camera Motion снова работает как был (выключенный остаётся выключенным) | 🔧 08.12: мышь влево-вправо кренила дрон, ходьба делала «шаг» (DVD) | `CameraMotion.java#hold` `Drone.java#onFrame` «goggles: Camera Motion off and kept off, back on after, its window read again» «Camera Motion the player had off stays off after the flight» «not flying: Camera Motion untouched» |
| О18 | С OldPoint (вид сверху, Workshop 3815999052): надел очки в виде сверху — в очках картинка дрона, а не персонаж сверху; колесо и средняя кнопка мыши в полёте ничего не крутят; снял очки — снова вид сверху с тем же поворотом; без вида сверху OldPoint не трогается | 🔧 11.12 возврат после очков с повтором | `CameraMotion.java#holdOverhead` `Drone.java#onFrame` «OldPoint overhead: out for the flight» «out again if it comes back, not asked back in the» «knocked back down after going up is asked again» «OldPoint not overhead before the flight: left alone» |
| О19 | С OldPoint без очков: вид сверху висит над дроном, дрон в центре; поворот, наклон и зум остаются OldPoint'а; надел очки — картинка дрона, снял — снова над дроном; приземлился — вид сверху снова над персонажем | 🔧 11.12 | `Drone.java#anchorOverhead` `Drone.java#pose` `CameraMotion.java#overheadOn` «without OldPoint there is no overhead view» |
| О16 | OSD не забирает клики: ПКМ по земле, окну, предмету и ЛКМ в инвентаре работают с модом — в полёте и без | 🔧 08.12: OSD на весь экран съедал каждый правый клик в игре (DVD: в одиночке ПКМ не работал); 08.12: после ЛКМ OSD поднимался поверх всех окон и ЛКМ в инвентаре не работал (DVD) — теперь всегда снизу | `VFPV_OSD.lua#onRightMouseDown` «the OSD lets every click through to the game» |
| О17 | F8 (HUD) прячет все приборы, метки сброса и горизонт — остаётся только картинка с помехами; ещё раз F8 — всё вернулось; клавиша переназначается в настройках | 🔧 09.12 новое | `VFPV_OSD.lua#toggleHud` `VFPV_OSD.lua#feedIn` «the HUD key takes every reading off the picture» |

## Звук

| № | Что должно быть | В игре | Следит |
|---|---|---|---|
| З1 | Моторы 5": не заикается, тон за оборотами, идёт от дрона | ❔ | `VFPV_Sound.lua#seen` `fpv_motor.wav` «each drone has its own motors» |
| З2 | Стекло звучит всегда | 🔧 | `VFPV_Sound.lua#glass` |
| З3 | Удар — треск помех в очках, звук самой игры | 🔧 | `VFPV_Sound.lua#bang` |
| З4 | Зомби слышат моторы, громче газ — дальше; тинивуп — приманка: 40 клеток на висении, 60 на полном (5" — до 46) | 🔧 08.12 тинивуп громче | `VFPV_OSD.lua#motorNoise` «full throttle is heard 46 squares off» «a whoop is the lure» |
| З5 | Чужой дрон слышен на сервере | ❔ | `VFPV_Net.lua#mine` `VFPV_Net_Server.lua` «and over the wire too» |
| З6 | Животные убегают от моторов; дикие слышат втрое дальше, домашние тоже пугаются | ❔ | `VFPV_OSD.lua#motorNoise` «and animals are told» «that tells animals is still the one» |
| З7 | Зомби вдали от персонажа в кадре дрона: двигаются ровно, не рывками «в 10 раз быстрее», не исчезают | 🔧 27.11: бегали рывками и пропадали — игра считала их невидимыми для персонажа; теперь вокруг дрона они видимы | `Sight.java#alpha` `Drone.java#nearDrone` «a zombie under the drone is in its picture» «updateAlpha(IFF)» |

## Модель

| № | Что должно быть | В игре | Следит |
|---|---|---|---|
| М1 | Со стороны красиво, детали на местах | ✅ 25.11 `d79115b` | `Airframe.java#draw` `airframe.mesh` «the mesh in the jar has four whole drones» |
| М2 | Наклон модели совпадает с видом из очков | 🔧 | `Airframe.java#matrix` `Drone.java#pose` «flown upside down, it is drawn upside down» |
| М3 | Каждый винт крутит свой мотор | 🔧 | `Airframe.java#frame` `Airframe.java#hub` «the first propeller is front right» |
| М4 | Из очков видно винты, камера на носу | 🔧 | `Airframe.java#fromLens` «its rim is in the picture» |
| М5 | Пока дрон летит, персонаж стоит на месте видимый (в очках, с пультом), его тело не рисуется внутри дрона | ✅ 27.11 `62fe9e3` | `Drone.java#pose` |
| М6 | В полёте со стороны Tinywhoop выглядит как Tablas или PillBody (не как 5"), Delivery 7" — как Delivery 7"; из очков у каждого свои винты на своих местах; Tinywhoop размером с настоящий, около 9 см, и на полу, и в руке, и на рюкзаке — заметно меньше 5"; хитбокс 4.5 см | 🔧 09.12 размер | `Airframe.java#draw` `VFPV_Thing.lua#become` «a Tinywhoop's props stand nearer in than a 5\"'s» |
| М7 | Заряд виден на дроне: у 5" (Kamikaze) — ванильный заряд со скотчем и поджигом снизу, у Delivery 7" — в клещах; сбросил — клещи раскрыты. Заряды берутся из установленной игры, в моде их нет | 🔧 27.11: Molotov в клещах держался за край и торчал вбок — теперь клещи под центром масс каждого заряда | `Vanilla.java` `Airframe.java#readCharges` «bottom is where the modeller measured it» «under the frame and within it» |
| М8 | Свои иконки у очков, пульта, Tablas, PillBody, Bleatley, Delivery 7" и у четырёх плат (разные цвета); иконки дронов и рам — вид строго сверху, в инвентаре читаются | 🔧 05.12: иконки в инвентаре не читались, DVD выбрал вид сверху | `VFPVDrone_gear.txt` `VFPVDrone_items.txt` |
| М9 | Delivery 7" — отдельный предмет: своего вида, не спутать с 5": корпус — зелёный пластиковый ланчбокс (в полёте с родной наклейкой ланчбокса-аптечки с крестом из игры, на полу и в руке без неё) с белыми защёлками и наклейкой с ракетой, батарея на крышке, полозья, мачта GPS и две антенны; лежит на полу своей моделью, ПКМ «Лететь», летит как Lifter и сбрасывает груз клещами; лёг после полёта — стоит на ножках, они не уходят в землю | 🔧 05.12: ножки на полу уходили в землю; от 5" было не отличить — новый вид, корпус из ланчбокса, зелёный (DVD); ножки на полу теперь видны (DVD 06.12) | `VFPVDrone_items.txt` `VFPV_Thing.lua#become` `Drone.java#itemLift` `Airframe.java#box` `Airframe.java#readLid` «stands on its legs» «the lunchbox sticker is a cover» |
| М10 | ПКМ по заряду — «Прикрепить к: Bleatley» (или «Зажать в клещах: Delivery 7\"»), ПКМ по дрону — «Прикрепить заряд» и выбор из тех, что есть; на 5" уходит скотч (2 отрезка, петарде 1; в мотке 4), персонаж возится; без скотча пункт серый с подсказкой; «Снять» возвращает заряд в инвентарь; заряд взлетает с дроном и после посадки остаётся на нём; если дрон в руке или лежит на полу — заряд виден на нём сразу, не надо убирать и брать заново; у Delivery 7" с зарядом на полу и в руке клещи сжаты на заряде | 🔧 05.12: модель в руке не менялась, когда цепляли заряд; у Delivery 7" не было модели с зарядом (DVD) | `VFPV_Tape.lua` `VFPV_Thing.lua#charged` `Drone.java#hang` «a pipe bomb is taped on with two goes of tape» «a Molotov taped on goes up on it» «shows on it at once» «with a charge in its jaws looks it» «a drone lying on the floor shows» |
| М11 | Детали дрона — отдельные предметы со своими иконками и моделями на полу: мотор (5", 7", Whoop), камера, антенна (общие у 5" и 7", и одни на Tablas и PillBody — разные у них только рамы), рамы четырёх дронов; «всё снаряжение» выдаёт по одной. Снимать и ставить их отвёрткой — следующий шаг | ❔ | `VFPVDrone_parts.txt` |
| М12 | ПКМ по дрону → «Внешний вид» → «Винты» и «Моторы»: 7 цветов и «Заводские»; винты и моторы своего цвета на полу, в руке, на рюкзаке и в полёте (диски винтов тоже); «Заводские» у обоих — как было; дрон, лежащий на полу, перекрашивается сразу | 🔧 06.12: на лежащем дроне винты не менялись — игра не перерисовывала клетку (DVD); на полу теперь меняются (DVD 06.12), в полёте не проверено | `VFPV_Looks.lua` `VFPV_Thing.lua#colorTail` `VFPV_Thing.lua#dress` `Airframe.java#draw` «the Looks menu offers seven colours» «in all 49 colours» «a drone lying on the floor shows» |
| М13 | 5" (Kamikaze), на котором летят после Delivery 7", снова взрывается вместе с зарядом и летает как 5", а не сбрасывает заряд, как Delivery | 🔧 06.12: после Delivery камикадзе сбрасывал бомбу (DVD) | `VFPV_Debug.lua#build` «a Kamikaze flown after a Delivery goes off» |
| М14 | ПКМ по Delivery 7" → «Внешний вид» → «Корпус»: зелёный (по умолчанию), синий, розовый — ланчбоксы из игры; корпус своего цвета на полу, в руке и в полёте, в полёте с родной наклейкой того же ланчбокса; винты и моторы красятся поверх; у других дронов пункта нет | 🔧 06.12: новое (DVD) | `VFPV_Looks.lua` `VFPV_Thing.lua#colorTail` `Airframe.java#readLid` «a Delivery's lunchbox is green, blue or pink» «in a blue and a pink lunchbox» «is the green one, its lid on the» «sticker sits where the green one's does» |

## Дрон как вещь

| № | Что должно быть | В игре | Следит |
|---|---|---|---|
| Д1 | Дрон один и тот же: сумка, воздух, пол. Вылет не создаёт второго, посадка кладёт тот же | 🔧 | `VFPV_Thing.lua#syncParked` `VFPV_Thing.lua#putDown` `VFPV_Thing.lua#lift` «one drone and the same one everywhere» |
| Д2 | Лежит, как упал; подобранный взлетает от пилота | 🔧 | `Drone.java#itemTurn` `Drone.java#parkedAt` «the item on the floor lies as the drone lay» |
| Д3 | Вылет забирает дрон из сумки, рук, с рюкзака или лежащий рядом; нет дрона — так и пишет | 🔧 | `VFPV_Thing.lua#sendUp` `VFPV_Thing.lua#mine` «one drone and the same one everywhere» |
| Д4 | X (было F8) входит и выходит; из очков в воздухе — моторы глохнут | 🔧 28.11: вызов перенесён с F8 на X | `VFPV_OSD.lua#goOut` `Drone.java#leave` `Drone.java#land` «in the air the motors stop and the goggles stay» |
| Д5 | Beeper: Drop без очков — пищит, зомби слышат | ❔ | `VFPV_Boom.lua#beeper` «one press is one beep a second» |
| Д6 | Заряд, вода и груз остаются при дроне, когда его подобрали, положили и перезашли в игру | ❔ | `Drone.java#state` `Drone.java#recall` `Drone.java#lieAt` «with the pack and the water it had» |
| Д7 | Перезашёл: дрон лежит, где оставил; вышел из игры в полёте — он в сумке | ❔ | `VFPV_Thing.lua#wake` `Drone.java#forget` «another world: nothing lies there» |
| Д8 | ПКМ по дрону на полу или в инвентаре — «Подключить пульт: …», полоска 3 секунды: ничего не взлетает, над головой «Пульт подключён: …»; X поднимает его — с пола оттуда, где лежит, из сумки — из сумки; дрон в руке всё равно идёт первым; прежний подключённый остаётся лежать. Tablas и PillBody летают как Tinywhoop, Bleatley как 5" (сборка стенда сохраняется, пока тип не сменился) | 🔧 08.12: к дрону на полу подходит, присаживается и возится над ним, как при подборе с пола; из инвентаря — стоя (DVD). 04.12: было «Лететь на …» и сразу взлетало — теперь подключение отдельно, взлёт по X (DVD); 27.11: меню не было | `VFPV_Thing.lua#connect` `VFPV_Thing.lua#become` `VFPV_Thing.lua#worldMenu` `VFPV_Thing.lua#crouchAt` «connected to on the floor, the pilot crouches over it» «the menus offer the one on the floor» «connecting from the menu flies nothing yet» «picked on the floor, it goes before the bag» «connected to one in the bag, X takes that one» «but one in the hand goes before it» «a 5\" after a 5\" keeps its build» |
| Д9 | Tinywhoop (Tablas, PillBody) с пола кладётся в инвентарь; «убрать модели» на стенде убирает и их | ✅ 06.12 `a7b14e0`: кладутся (DVD) | `VFPV_Thing.lua#sweep` |
| Д10 | Названия по-русски: «5\" дрон Bleatley», «Tinywhoop Tablas», «Очки FPV», «Пульт FPV»; сел с грузом — «5\" дрон с коктейлем Молотова» и т. п., без груза — снова просто дрон | ❔ | `VFPV_Thing.lua#rename` `Drone.java#loadKind` «landed with a Molotov it is named for it» |
| Д11 | Tinywhoop в руке взлетает с пола, как 5": присел, поставил, очки, пульт — не с ладони | 🔧 08.12: поднимался с ладони, когда опускались очки — теперь как остальные (DVD). Взлёт с ладони в Java (launchFromHand) остался, но из Lua больше не зовётся | `VFPV_Thing.lua#nextLaunch` «the whoop in the hand is put down on the floor too» «and not off the palm» |
| Д12 | Вызов дрона: летит тот, что в руке, даже если подключён другой; если в руке нет — подключённый, потом последний, на котором летал (помнится в сохранении), хоть с рюкзака. Любой дрон из руки или сумки, Tinywhoop тоже, — присел и поставил перед ногами, потом очки и пульт; картинка переходит на дрон, когда очки опущены. Подключённый с пола летит своей сборкой и звучит своим звуком. Второе нажатие во время анимации ничего не делает; пошёл посреди — не взлетает | 🔧 08.12: Tinywhoop больше не с ладони (Д11). 04.12: с дроном в руке взлетал старый подключённый — игра его помнила, а мод уже нет | `VFPV_Wear.lua#launchClip` `VFPV_Thing.lua#nextLaunch` `Drone.java#launchOn` `Drone.java#eyes` «put down first, on the clip's event» «the whoop lying connected goes up as a whoop» «a whoop in the bag is put down from the hand too» «the last one flown is kept with the save» |
 «the one in the hand goes even when only Java remembers one connected» |
| Д13 | Аккумулятор: ПКМ по дрону — «Снять аккумулятор (72%)», в инвентаре появляется банка с этим зарядом; без банки дрон не взлетает и говорит почему; «Поставить аккумулятор» — выбор из подходящих (5" — 4S, Delivery — 6S, Tinywhoop — обычная батарейка игры); банки 5" и Delivery заряжаются в автомобильной зарядке игры (ПКМ по зарядке на полу → «Подключить аккумулятор», включить, нужно электричество), станция мода Battery Charger тоже их берёт; у банки полоска заряда, как у батарейки; при наведении на дрон и банку видно, сколько заряда и что примотано; дрон без банки — с пустым ремнём или скотчем (на полу, в руке, и снятый с рюкзака) | 🔧 08.12: в зарядке банка почти не заряжалась (DVD «долго заряжаются»): у банки было 100 делений, зарядка за кадр добавляет меньше деления и округляет вниз. Теперь 100 000, как у автоаккумулятора; наша банка заряжается за игровой час (зарядке ставится скорость, когда банку вставили; автоаккумулятор — по-прежнему 6 ч; банку, которая уже стояла в зарядке, переставить). Банка 5" теперь 4S 2200 вместо 1300: полёт ~5–7 мин вместо 3–4 (DVD «посильнее»), настройка «Ёмкость» переименована, старое сохранённое 1300 не читается; старые банки пересчитываются один раз, заряд сохраняется (проверить: банка из старого сохранения показывает тот же %). 04.12: своей станции больше нет, Tinywhoop на батарейке | `VFPV_Pack.lua` `VFPV_Thing.lua#hangFrom` `Drone.java#packTo` «a pack comes off with what it had, a Tinywhoop's is the game's battery» «the car charger fills ours in an hour» «so the pack lasts 4..8.5 minutes at half throttle» «are car batteries to the game's charger» «without a pack it does not go up» «a pack put on goes up with its own charge» «a pack put on at half is half» |
| Д14 | Сборка (меню крафта, «Электрика»): Tablas и PillBody — рама, 4 моторчика, камера, антенна, лом; Bleatley 5" — рама, 4 электромотора, камера, антенна, 2 лома, провод; Delivery 7" — то же плюс динамик, антенна дальней связи, 3 лома. Отвёртка. Собранный дрон без аккумулятора | ❔ | `VFPV_Craft.lua#assembled` `VFPVDrone_recipes.txt` «a drone put together has no pack» «crafts and the loot name» |
| Д15 | «Разобрать …» — отвёрткой, без изучения: детали обратно (у Delivery и динамик), аккумулятор с тем зарядом, что был, и примотанный заряд — в инвентарь | ❔ | `VFPV_Craft.lua#dismantled` «taken apart gives back its pack and its charge» |
| Д16 | Детали из ванильного (v2): рама Tablas — из обезболивающего, PillBody — из антидепрессантов (вся пачка, плюс проволока и изолента; подсказка «Таблетки высыпал…»); моторчики — разобрать пейджер или CD-плеер (4 шт.); электромоторы — «Разобрать фен» (2 шт. и лом); рама 5" — из ПУСТОЙ бутылки отбеливателя и 2 труб; рама Delivery 7" — из ПУСТОГО ланчбокса (любого из двух), 3 труб и изоленты; камера 5" — из фонарика и фотоаппарата; антенна Delivery — из радиопередатчика; аккумуляторы — из целых батареек (1, 4, 6 штук, у 4S и 6S ещё резинка), выходят пустыми | 🔧 05.12: рама 7" была из листа металла, теперь из ланчбокса (DVD) | `VFPVDrone_recipes.txt` «every craft has a name in the menu» «go in whole» «only an empty one» |
| Д17 | Рецепты по ступеням Электрики: вупы, пульт, очки — журнал «Вертолётик своими руками», от Электрики 1, сами на 3; 5" и фен — «Юный техник: квадрокоптер», от 3, сами на 6; Delivery — брошюра «Груз на подвесе», от 5, сами на 8. Журнал без уровня не даёт сделать (рецепт серый); «Изучить» чужого дрона открывает его рецепты, уровень всё равно нужен | ❔ | «the magazine teaches all» «no magazine above its step» |
| Д18 | Лут: готовых 5" и 7" в магазинах нет, изредка в гаражах; вупы — в магазинах и среди игрушек; моторов в магазинах мало; базовый журнал частый, продвинутый в 2–3 раза реже, брошюра редкая (и на военных складах) | ❔ | `VFPV_Distributions.lua#add` «go into the game's loot lists» «loot lists are the game's own» |
| Д19 | Износ: после полёта состояние дрона падает — немного за минуты с моторами (0.3% в минуту), 6% за краш; с высоким Обслуживанием вдвое медленнее. Сломанный (0%) не взлетает и говорит «сначала почини» | ❔ | `Drone.java#takeWear` `VFPV_Craft.lua#wear` «come off the drone when it lands» «broken it does not go up» |
| Д20 | Починка: ПКМ по дрону в инвентаре → «Починить (N%)», нужны отвёртка и электронный лом; кусок лома чинит 10% и +1% за уровень Электрики, даёт 5 опыта Электрики, дальше сам продолжает, пока есть лом и износ; без отвёртки или лома пункт серый с подсказкой | ❔ | `VFPV_Craft.lua#repairOnce` «a piece of scrap repairs more with Electricity» |
| Д21 | Три журнала свои: на полу плоский журнал с обложкой (FPV — Tablas, FPV PRO — Bleatley на закате, FM 4-137 — оливковая брошюра с чертежом Delivery и штампом CLASSIFIED), в инвентаре свои иконки, все три легко различить; в руке при чтении — ванильный журнал | ❔ | `VFPVDrone_items.txt` |
| Д22 | У каждого дрона, детали, аккумулятора, очков и пульта своя подсказка при наведении в духе игры: шутка, потом из чего делается, в каком журнале рецепт и как пользоваться (у дронов — «ПКМ подключить, X взлёт»); у пульта под ней — к чему подключён | ❔ | `VFPVDrone_items.txt` `VFPVDrone_gear.txt` `VFPVDrone_parts.txt` «items each say in the game what they are» |
| Д23 | ПКМ по дрону, аккумулятору или заряду: пункты мода («Лететь», «Подключить», «Снять/Поставить аккумулятор», «Внешний вид», заряд, разборка) — вверху меню, пункты игры под ними | 🔧 06.12: терялись внизу, под пунктами игры (DVD) | `VFPV_Hook.lua#lift` «the mod's options are at the top of a right-click menu» |
| Д24 | Профессия «Дроновод»: Электрика 3 (хватает на 5"), знает без журнала вупы, 5", пульт и очки (Delivery — нет); начинает с 5" (Bleatley), запасным аккумулятором, очками, пультом и отвёрткой; у электрика этих рецептов нет | 🔧 06.12: новое (DVD); иконка своя от моделлера, DVD принял | `VFPVDrone_profession.txt` `registries.lua` `VFPV_Start.lua#kit` «the drone pilot knows the whoops» «makes all it knows» «has its own icon» «the drone pilot starts with the 5\"» «and on a server it is the server that gives it» |

## Payload

| № | Что должно быть | В игре | Следит |
|---|---|---|---|
| Г1 | Тумблер Payload — предохранитель, Drop без него не бросает | ✅ 27.11 `62fe9e3` | `Drone.java#payloadSwitch` `Drone.java#dropSwitch` «a charge on its safety does not fall» |
| Г2 | Метка, куда упадёт: видно и понятно | ✅ 25.11 `14aedc2` | `Drop.java#impact` `Drone.java#dropAim` «standing still it lands underneath» |
| Г3 | Pipe Bomb, Aerosol: взрыв, видно, ломает стены, убивает, в том числе у земли в яме | 🔧 | `VFPV_Boom.lua#at` `VFPV_Boom.lua#breach` `Blast.java` «two booms are two explosions» «a blast against a wall opens it» «a drone in a dip, a hand under nought» |
| Г4 | Камикадзе: взрыв там, где ударился, дрона больше нет | ✅ 27.11 `62fe9e3` | `Drone.java#blowUp` «live, it goes off where it hit» |
| Г5 | Molotov: поджёг — 15 с, красная камера, таймер | 🔧 | `Payload.java` `Drone.java#dropOrLight` «lit, a knock breaks it» |
| Г6 | Петарда, дым, Flame Trap | ❔ | `Payload.java` `VFPV_Boom.lua#at` «a firecracker cares for its fuse» |
| Г7 | Noise Maker, Alarm Clock, Siren: тумблер вверх (с клавиатуры F) — через 5 с звучит прямо с дрона, вниз — замолчал; батарейки на минуту звона всего: выключил — остаток сохраняется, села — больше не звенит; можно оставить и выйти; уводят зомби | 🔧 27.11: звенел без конца, если включать заново — теперь садится | `Payload.java` «an alarm made live rings in five seconds» «and then its battery is flat and it is quiet» `VFPV_Boom.lua#ring` «rings for a minute and does not go off» |
| Г8 | С грузом тяжелее | ✅ 27.11 `62fe9e3` | «with a pipe bomb on it climbs slower» |
| Г9 | Клавиша Payload (по умолчанию не назначена): на земле вешает груз, в полёте взводит, не теряет | 🔧 | `VFPV_OSD.lua#nextPayload` «F6 hangs it on the ground and makes it live in the air» |
| Г10 | Один тумблер на всё: Kamikaze — взводит, взрыв от удара; Drop (Lifter) — сбрасывает, и груз уже активен (горит, звенит); положение 1 — выключено, 3 — включено | ✅ 25.11 `7899f85` | `Drone.java#oneSwitch` `Drone.java#oneControl` `Drone.java#payloadSwitch` «: a switch left up at take-off lets nothing go» «: and it leaves live» |
| Г11 | Взвод сразу, как щёлкнул: не раньше 2 с от вылета и не ближе 3 м, дальше без задержки | 🔧 | `Drone.java#payloadFromPilot` `Drone.java#armWait` «: and in the first two seconds it is refused» |
| Г12 | Сброшенные Noise Maker, Alarm Clock, Siren лежат на полу, можно поднять | ❔ | `VFPV_Boom.lua#at` «and dropped it lies there» |

## Снаряжение

| № | Что должно быть | В игре | Следит |
|---|---|---|---|
| Н1 | Очки надеваются, ПКМ поднимает и опускает | ✅ 27.11 `62fe9e3` | `VFPV_Wear.lua#swap` `VFPVDrone_gear.txt` «models, textures, worn things and items are named» |
| Н2 | Controller на шее и в руках, сидит на куртке и разгрузке | ❔ | `VFPV_Wear.lua#swap` `VFPVDrone_gear.txt` |
| Н3 | Вылет ждёт, пока очки опустятся; без пульта на себе не взлетает и пишет, чего не хватает | 🔧 08.12: без очков теперь взлетает (Н9). 27.11: раньше без снаряжения взлетал сразу | `VFPV_Wear.lua#missing` «with no controller it does not go at all, and says so» |
| Н4 | Анимации пилота: стоя, сидя, в кресле; лёжа — только поверх Viewpoint Advanced Movement | 🔧 08.12: кнопку дрона жали часто — дрон летал, а персонаж стоял без позы (DVD): нажатие, пока очки ещё снимаются, разворачивает ту же позу обратно. 08.12: крадучись пульт висел у пояса, не в руках (DVD) — в клипах _sneak кость Prop1 осталась на месте ремня; `tools/sneak_props.py` ставит её в руки по стоячим клипам, сборка проверяет. 06.12: крадучись (C) руки уходили за спину к пульту у бёдер (DVD) — клипы _sneak от моделлера: руки перед грудью, пульт крадучись в руках, ремень снят на это время. 27.11: клипы двигают только руки, кисти и голову, тело живое от игры; ни одного кадра TIS или VPAM; своих поз лёжа больше нет | `VFPV_Wear.lua#animEvent` `VFPV_Wear.lua#update` `VFPV_Wear.lua#crouch` `FPV_PilotActive_sneak.x` `FPV_PilotIdle_sneak.x` `FPV_Start_sneak.x` `FPV_Stop_sneak.x` «crouched at the radio» «animations have the mesh the game asks for» «on, flying, off, and it ends» «in again while the goggles come off» `VFPV_Wear.lua#out` |
| Н5 | Дроны на рюкзаке: место подогнано под каждую сумку | ❔ | `VFPV_Gear.lua` `VFPV_BackData.lua` «every place on every bag has an attachment» |
| Н6 | «Прицепить» без рюкзака говорит, что нужен рюкзак | ❔ | `VFPV_Wear.lua` «with nowhere to hang it the menu says» |
| Н7 | Дрон виден в руке: Tablas и PillBody на ладони перед грудью, в правой и в левой руке, размером как на полу; Bleatley — позже, двумя руками | 🔧 05.12: запястье перекручивалось «конфетой» (кручение кисти в IK со сдвигом 90°), крадучись 5" уезжал на 7 см — клипы перевыгружены; в ходьбе дрон чуть плывёт относительно ладони, как ванильный фонарик; 27.11: в руке модели не было; позы удержания из Blender подключены к Tinywhoop | `VFPVDrone_gear.txt` `FPV_HoldWhoopR.xml` `FPV_HoldWhoopL.xml` |
| Н8 | 5" и Delivery 7" в руке: видны, держатся сбоку за корпус (пальцы под рамой), рука не вытягивается; 5" с зарядом на полу и в руке — со скотчем и трубкой снизу (на рюкзаке без заряда — решение DVD) | ❔ | `VFPVDrone_items.txt` `VFPV_Thing.lua#dress` «a pipe bomb is taped on with two goes of tape» |
| Н9 | Без очков дрон летит со стороны: картинка персонажа, без OSD и без аналоговой линзы, взгляд сам держит дрон в центре, мышью можно поправить | ❔ 08.12 новое (DVD) | `VFPV_Wear.lua#bare` `Drone.java#keepInSight` `Drone.java#lookGap` «without goggles it flies seen from outside» «a drone to the south of an eye looking east is +90» «is 16 further, not 344 back» |

## Пульт и F10

| № | Что должно быть | В игре | Следит |
|---|---|---|---|
| У1 | F10 открывается сразу, без зависания и калибровки | ✅ 24.11 `2e0e545` | `VFPV_Setup.lua#toggle` `VFPV_Setup.lua#isKeyConsumed` «the setup window drew all six of its pages» |
| У2 | Окно ровное, шрифт читается, кривые rates видны | 🔧 | `VFPV_Setup.lua#frame` `VFPV_Setup.lua#curve` `VFPV_Setup.lua#ratesPage` |
| У3 | Стики в F10 двигаются | 🔧 | `VFPV_Setup.lua#sticks` `VFPV_Setup.lua#stickBox` |
| У4 | Привязка: нажал строку, двинул орган, назначилось; Esc отменяет | 🔧 | `VFPV_Setup.lua#onBind` `Radio.java#catchBinding` `Radio.java#cancelBinding` «arm binding finished» |
| У5 | Снятая привязка остаётся снятой после перезапуска | 🔧 | `Radio.java#unbind` `Radio.java#save` «a function taken off stays off after a restart» |
| У6 | Один тумблер на две функции — предупреждение | ❔ | `Radio.java#sameSource` `Diag.java#checks` «one channel twice is one source» |
| У7 | Калибровка: центр и края, сохраняется | ❔ | `Radio.java#finishEnds` «saved and loaded again gives the same map» |
| У8 | Клавиши F3–F10 меняются в настройках игры, снятая не возвращается | 🔧 | `VFPV_OSD.lua#declareKeys` `VFPV_OSD.lua#keyFor` |
| У9 | Пульт не водит персонажа в полёте | ❔ | `GamePad.java` |
| У14 | Летишь с клавиатуры — персонаж стоит: не ходит, не бьёт на Space, не приседает на C; сел — снова свой | 🔧 27.11: в 0.5.204 Viewpoint отказал всему аддону (Refused) — не было hooks.targets; добавлено | `Hands.java#inputMode` `Drone.java#handsBusy` «getInputMode which keys are its own» «hooks.targets in addon.properties lists» |
| У15 | Выбор, на чём лететь (F10, под строкой пульта): любом → каждое подключённое → клавиатура; помнится после перезапуска; выбранное отключили — другое не подхватывается | ❔ | `Radio.java#pick` `Radio.java#devices` `Drone.java#pickDevice` `VFPV_Setup.lua#nextDevice` «the device button goes round» «choosing the gamepad lets go of the radio» «the keyboard chosen, nothing plugged in is taken» |
| У10 | Кабель вынул и вставил: мод ждёт свой пульт, сам находит, дрон не запускается и не дёргается | 🔧 | `Radio.java#choose` `Radio.java#poll` `Drone.java#newRadio` «with its cable out nothing else flies the drone» «a switch that is up when the radio comes back» |
| У11 | vJoy не берётся вместо пульта; vJoy или пульт, которых не трогали, не отнимают дрон у клавиатуры | 🔧 27.11: пульта не было, взялся vJoy с газом посередине — Arm не включался; теперь устройство летает, только когда его тронули (или оно выбрано / откалибровано) | `Radio.java#flies` «a device nobody has touched leaves the drone to the keys» `Radio.java#choose` «the calibrated radio is picked over vJoy» |
| У12 | Мастер (F10): щёлкнул всем, предложена раскладка по тому, что пришло с любого пульта; принял — работает и сохранено | 🔧 06.12: трёхпозиционный, щёлкнутый быстрее секунды, принимался за кнопку — теперь три положения это три положения. 26.11: Mode (ch8) щёлкал, мастер его не увидел (DVD) | `Survey.java` `Radio.java#applySurvey` `VFPV_Setup.lua#wizardPage` «a T8L: » «a button is never the Arm» «a three position switch flicked round quickly» «the wizard is used only when it has found something» |
| У16 | Каналы из F10 остаются после перезапуска: Mode на 8-й оси не возвращается на 6 со страницы настроек Viewpoint | ❔ | `Drone.java#pageChannel` `Radio.java#load` «once F10 or its file has, the page does not move it» |
| У13 | Пока назначаешь тумблер или идёт мастер, дрон на него не отвечает | 🔧 | `Drone.java#onFrame` `Radio.java#endSurvey` «and nobody has flicked anything» |
| У17 | ПКМ по пульту → «Отключить пульт: <дрон>» (пункт есть, только когда подключён), полоска 3 секунды: дрон остаётся лежать, где был, следующий X — на том, что в руках или в сумке | 🔧 04.12: отключалось мгновенно, без имени дрона (DVD) | `VFPV_Thing.lua#letGo` «the transmitter's menu lets go» |
| У18 | С клавиатуры Space поднимает дрон и с модом Advanced Movement (у него на Space прыжок, и он прячет её от игры) | ❔ | `VFPV_OSD.lua#held` «Space flies the drone up even when another mod hides it» |
| У19 | Подсказка пульта при наведении: к какому дрону подключён и сколько до него метров; «с собой», если он в сумке; «ни к одному», если не подключён | ❔ | `VFPV_Thing.lua#radioTip` «the transmitter says on its hover» |
| У20 | F10 в том же зелёном стиле, но удобнее: у разделов слева иконки предметов мода; «Управление» на трёх вкладках (Оси / Полёт / Камера и груз), ничего не вылезает за низ окна; калибровка внизу каждой вкладки; кнопки Mode «1 2 3» не налезают на подсказку; реверс оси — переключатель со словом «реверс» вместо «[ ]»; внизу кнопки без несуществующих F2/F5/F6/F8 | 🔧 05.12: Drop уходил под нижнюю полосу, Mode налезал на подсказку, «[ ]» непонятно (DVD) | `VFPV_Setup.lua#tabs` `VFPV_Setup.lua#switch` `VFPV_Setup.lua#icon` `VFPV_Setup.lua#widgetWidth` `VFPV_Setup.lua#nav` «bind rows between them, not 10» |
| У21 | F10 → Rates: вписал имя → «Сохранить» (если такое имя уже есть — спрашивает «Заменить?»); «Загрузить» — ячейка, по нажатию выпадает список профилей, выбрал строку — загружен, нажатие мимо закрывает список; «удалить выбранный» (последний не удаляется); вид кривой Betaflight / Actual / KISS / Quick; у Roll, Pitch, Yaw по три числа с − и +, справа макс °/с; правки летят сразу, у имени в ячейке «*» и надпись «не сохранено», загрузка другого профиля их сбрасывает; после перезапуска сохранённое на месте (Zomboid/fpv-rates.cfg) | 🔧 05.12: профили были стрелками, «новый»/«переименовать», каждое нажатие сразу в файл (DVD: «надо не стрелки а типо написать текст… загрузка это ячейка… список») | `Rates.java` `VFPV_Setup.lua#ratesPage` `VFPV_Setup.lua#onRateSave` `VFPV_Setup.lua#confirm` `VFPV_Setup.lua#stepper` `Main.java#rates` «the rates page saves under the typed name» «reaches the file only on Save» «comes back from the file as it was left» «loading another drops what was not saved» «quick 200 / 670» |
| У23 | F10 → Rates: под Roll/Pitch/Yaw строка «Газ» — Thr Mid, Thr Expo, Thr Limit (как в Betaflight), с − и +; при Mid 0.50, Expo 0.00, Limit 100% газ как раньше; Limit 80% — на полном стике тяга 80%; Expo — газ мягче около Mid. Любое число (и рейты, и газ) нажал — открылось поле, вписал, Enter — встало, округлилось до шага и в пределы; запятая и «%» тоже понимаются; профиль с газом сохраняется и загружается | 🔧 08.12: DVD: «нужны настройки thortle, mid, hlide… и expo… вручную вписывать выделяешь цифру и пишешь» | `Rates.java` `Rates.java#set` `VFPV_Setup.lua#commitNumber` `VFPV_Setup.lua#onNumberEdit` `Main.java#rateSet` «Limit 80 caps full stick at 0.8» «a typed number is rounded to its step» «a line from before the throttle curve keeps its defaults» «pressing a number does not open it» |
| У24 | На сервере раздел «Отладка» в F10 (телепорт, погода, бесконечная банка) видит только тот, кому сервер разрешает телепорт (админ): у обычного игрока его нет ни в списке, ни внизу клавишей «Стенд»; в одиночке — у всех, как раньше | 🔧 08.12: перед закрытой бетой на сервере DVD | `VFPV_Debug.lua#allowed` `VFPV_Setup.lua#onSection` `VFPV_Setup.lua#keyBar` «on a server hidden from a player» |
| У22 | F10 → Отладка на четырёх вкладках: Полёт (батарея, починка, бесконечный, со стороны, хитбоксы + сборки), Груз (бомбер, вид груза, сброс, выдать, самопроверка + наборы), Мир (зомби, погода, метки), Сервис (модель на земле, клавиша, перезагрузка); каждая кнопка ровно на одной вкладке, ничего не налезает | 🔧 05.12: всё на одной странице двумя колонками, вперемешку (DVD: «вкладыши категории… более конкретное») | `VFPV_Setup.lua#debugPage` `VFPV_Setup.lua#onDebugTab` «debug tabs, not one» |

## Отладка

| № | Что должно быть | В игре | Следит |
|---|---|---|---|
| Т1 | Сборки дронов переключаются | ✅ 24.11 `2e0e545` | `VFPV_Debug.lua#build` `Drone.java#applySpec` |
| Т2 | Погода переключается | 🔧 | `VFPV_Debug.lua#weather` |
| Т3 | Зоны столкновений видно | 🔧 | `VFPV_Debug.lua#draw` `Overlay.java` «a point straight ahead lands in the middle» |
| Т4 | Вид со стороны, бесконечная батарея, дрон с бомбой | ❔ | `VFPV_Debug.lua#watchToggle` `VFPV_Debug.lua#endlessToggle` `VFPV_Debug.lua#bomber` |
| Т5 | Всё снаряжение в инвентарь одной кнопкой, с зарядами и скотчем | 🔧 27.11: не было рюкзака — теперь выдаётся школьный; добавлены все заряды и два скотча | `VFPV_Wear.lua#giveAll` |
| Т6 | Чёрный ящик пишет полёт и не тормозит игру | 🔧 | `Recorder.java` «the black box wrote a file» |
| Т7 | Кнопка «зомби слышат, но не видят меня»: Ghost самой игры, зомби идут на звук дрона и не трогают пилота | 🔧 27.11: в Ghost зомби не слышали дрон — звук был от персонажа; теперь ничей | `VFPV_Debug.lua#ghostToggle` `VFPV_Debug.lua#ghost` «the bench's ghost is the game's own» |
| Т8 | Код без перезапуска: при запущенной игре `build.ps1 -Hot` подменяет Java (физика, рендер, столкновения) за пару секунд; если нужен перезапуск — так и пишет | ❔ | `HotSwap.java` |
| Т9 | F10 → стенд → «перечитать Lua»: меню, скотч, рюкзак, стенд обновляются без перезапуска; в воздухе не перечитывает; обработчики не двоятся; пишет «11 из 11» (с 09.12 и общие файлы: скотч, груз, крафт) | 🔧 09.12 пути shared | `VFPV_Debug.lua#reloadLua` `VFPV_Hook.lua` «a file read again is not hooked in twice» «every file the bench reads again is where it says» |
| Т10 | F10 → стенд → «полигон здесь»: вокруг персонажа на полу все дроны и все заряды, скотч, снаряжение в инвентаре, машина в 5 клетках севернее | ❔ | `VFPV_Debug.lua#provingGround` |
| Т11 | F10 → стенд → «набор для крафта: Tablas / PillBody / 5" / 7"»: всё, из чего этот дрон собирается с нуля, его журнал, отвёртка и плоскогубцы. Уровень Электрики — F6 (чит-меню Rax) → «Навыки» | ❔ | `VFPV_Craft.lua#giveKit` «things the crafting kits hand out are there» |
| Т12 | F10 → стенд → «самотест крафтов»: персонаж сам проходит все четыре дрона — набор, журнал, детали, сборка, износ, починка, разборка — настоящими крафтами игры, с анимацией. В конце на стенде «прошли N из 44 шагов, самый долгий кадр X мс», по шагу на строку в console.txt с меткой [VFPVTest]; шаг дольше 100 мс на кадр помечен LAG. Ставит Электрику 1/3/5 — для тестового персонажа | ❔ | `VFPV_SelfTest.lua#tick` «the crafts self-test walks every drone» |
| Т13 | F10 → стенд → «ДРОН В ИНВЕНТАРЬ»: 5", 7", Tablas, PillBody — каждая кнопка кладёт в инвентарь ровно этот дрон | 🔧 09.12: 5" не выдавался | `VFPV_Debug.lua#giveDrone` `VFPV_Setup.lua#onDrone` «each drone into the bag by its own button» «a click on each drone button reaches that button» |

## Сеть

В мультиплеере ни разу не запускали: всё ниже проверено только тестами.

| № | Что должно быть | В игре | Следит |
|---|---|---|---|
| И1 | Чужой дрон в воздухе виден: модель, наклон, винты крутятся, раскраска и заряд как у его пилота; движется плавно, без рывков (с 08.12 по эху: не замирает и не прыгает назад, пропал пакет — летит дальше четверть секунды) | 🔧 08.12 плавнее со скоростью | `Others.java#heard` `Others.java#at` `Others.java#hermite` `Airframe.java#others` `Main.java#wire` «half way there» «and looks as it was told» «its look once» «word early bends the path» «word late, and it carries on» «no jump back» |
| И2 | Сел или пилот вышел — чужой дрон пропадает сразу; улетел далеко — через 3 секунды | ❔ | `Others.java#gone` «three seconds without word and it is gone» «and gone at once when its pilot says so» |
| И3 | Десять дронов в разных местах не грузят сеть: ближним (до 60 клеток) 10 раз в секунду, до 150 клеток — 2 раза, дальше ничего; стоящий дрон — раз в секунду | ❔ | `VFPV_Net_Server.lua#command` `VFPV_Net.lua#mine` «a drone is told every time to those near it» «a drone standing still is told once a second» |
| И4 | Пилот, который смотрит через свой дрон далеко от себя, видит и слышит чужие дроны рядом со своим дроном | ❔ | `VFPV_Net_Server.lua#away` «a pilot near by their own drone» |
| И5 | Проверка без второго игрока: F10 → стенд → ПОЛЁТ → «эхо сети». В воздухе в 2 клетках восточнее летит двойник своего дрона, как его увидел бы другой игрок. На сервере он идёт туда и обратно через сервер; выключил — пропал | ❔ | `VFPV_Net.lua#heard` `VFPV_Net.lua#echoToggle` `VFPV_Net_Server.lua#command` «the echo puts one's own drone beside it» «and back to the pilot only for the echo» |
| И6 | Взрыв на сервере — у всех: урон, огонь, проломы в стенах, выбитые двери и стёкла остаются; сброшенная вещь лежит и у других; все рядом видят вспышку и картинку взрыва, слышат сирену, будильник, шумелку и пищалку. Шум для зомби — один раз, от пилота | ❔ | `VFPV_Boom.lua#world` `VFPV_Boom.lua#show` `VFPV_Boom.lua#beepAt` `VFPV_Net_Server.lua#command` «on a server a client shows its boom» «a boom is done to the world on the server» |
| И7 | Дрон как вещь на сервере: севший дрон видят и могут поднять другие, он лежит и после перезахода, с тем же зарядом, износом, грузом и раскраской. Поднял его с пола в воздух — у других он с пола пропал, не раздвоился. Вышел из игры в полёте — после захода он в сумке. Сел далеко от всех игроков — появится на месте, когда туда кто-то придёт | ❔ | `VFPV_Thing_Server.lua#command` `VFPV_Thing_Server.lua#place` `VFPV_Thing.lua#syncParked` «on a server the client asks and the server takes the drone out of the bag» |
| И8 | На сервере банку снять и поставить, заряд примотать и отмотать (и в челюсти Delivery), починить — и в сумке, и на полу: у других дрон на полу меняется сразу (модель, заряд), после перезахода всё на месте, лишних банок и зарядов не появляется. Чинится по одному клику на кусок лома. Разобранный по рецепту дрон отдаёт банку и заряд | ❔ | `VFPV_Thing_Server.lua#work` `VFPV_Thing_Server.lua#tell` `VFPV_Thing.lua#told` `VFPV_Thing.lua#ask` «puts a pack and a charge on and off, mends and paints, and says so» |
| И9 | На сервере раскраска (винты, моторы, корпус Delivery) видна у других, и на полу, и после перезахода. Очки вверх-вниз и пульт со строп в руки и обратно — другие видят, в сумке не появляется лишних очков и пультов | ❔ | `VFPV_Looks.lua#can` `VFPV_Thing_Server.lua#swap` `VFPV_Wear.lua#swap` «swaps goggles and transmitter» |
| И10 | На сервере дрон привязан к пилоту: чужой дрон на полу не поднимается в воздух случайно (ищется только свой), чужой из своей сумки не взлетает — «Чужой дрон: сначала перепрошей его на себя». В меню чужого дрона «Перепрошить на себя» — 30 секунд (обычное подключение 3), после этого он твой и летает. Взять чужой руками можно, как любую вещь. В подсказке дрона «Пилот: …». В одиночной игре ничего не меняется | ❔ | `VFPV_Thing.lua#othersOn` `VFPV_Thing.lua#connectOption` `VFPV_Thing.lua#foreignNear` «keeps each drone to its pilot until it is re-flashed, slowly» |
| И11 | Пилота убили в полёте: моторы выключаются, дрон падает и ложится там, где летел, и его можно найти и поднять (и на сервере, и в одиночке новым персонажем) | ❔ | `VFPV_Thing.lua#syncParked` «brings it down when the pilot dies» |
| И12 | На сервере камикадзе не ломает стены, двери и окна чужого сейфхауса; свой ломает как везде. Игроков взрыв ранит по правилам сервера (PvP выключен — не ранит) | ❔ | `VFPV_Boom.lua#breach` «a blast opens nothing in somebody else's safehouse» |
| И13 | Чужой дрон на полу, в руках и на спине у другого игрока виден в своей раскраске и с зарядом сразу, без перезахода; перекрасил — у других поменялось за секунду | ❔ | `VFPV_Thing.lua#dressNear` «dresses the drones of others» |
| И14 | Сервер не принимает дрон дальше 300 клеток от его пилота: взломанный клиент не взорвёт ничего на другом конце карты | ❔ | `VFPV_Net_Server.lua#command` «nothing from a drone further from its pilot than the world goes» |

## Поставка

| № | Что должно быть | В игре | Следит |
|---|---|---|---|
| В1 | Подписался и летаешь: ванильный Viewpoint, ничего настраивать не надо | ❔ | `Entry.java` `settings.properties` «Viewpoint accepts the settings file» |
| В2 | Настройки в Viewpoint совпадают с теми, что в моде | ❔ | `settings.properties` «settings read with a fallback» |
| В3 | Вместе с модом DLSS | ✅ 23.11 `8b06715` | `Entry.java` |
| В4 | Свои имена, чтобы не путаться с другими модами: у всего мода приставка VFPV (предметы, рецепты, файлы Lua, переводы, модели, иконки, звуки; анимации и Java — как были). После переименования всё на месте: дроны и детали в луте, рецепты в меню, иконки и модели, звуки, перевод, профессия. Старое сохранение теряет вещи мода | ❔ | «models, textures, worn things and items are named and all there» «every name they call is defined or a known global» |
| В5 | Вместе с Project Crossed (Workshop 3850167515): заражённые и банды Crossed идут на шум дрона так же, как обычные зомби (в грозу тоже); если Crossed прервал полёт (пилота схватили, казнят, подстрелили), картинка возвращается к пилоту, ничего не зависает | ❔ | `VFPV_OSD.lua#VFPVDrone.motorNoise` |

## Надо сделать

Подробности — в [ROADMAP.md](ROADMAP.md).

- [x] Дрон — одна и та же вещь: в сумке, в полёте, на полу и после перезахода (Д1, Д3, Д6, Д7)
- [ ] Запрет класть 5" в сумку 
- [ ] Привязка Controller к дрону по ПКМ, перепривязка чужого упавшего — дольше
- [ ] Сервер: кто управляет, решает сервер (чужой дрон уже видно — И1–И4, в игре не проверено)
- [ ] Радио: две связи, глушилки, треск в приёмниках рядом
- [ ] Дрон в руке (модель в ладони) — моделер
- [ ] Вылет: Whoop с ладони, 5" с пола — моделер
- [ ] Whoop летают: Tablas и PillBody
- [ ] Урон дрона: состояние 0–100 %, ступени, треснувшая картинка, смена батареи (ROADMAP, «Урон дрона»)
- [ ] Модель Delivery для Drop: вещь, полёт, клешни
- [ ] Payload: свой груз из сумки, активатор поджига, время будильника, Siren крафтом, груз видно на дроне
- [ ] Buzzer крафтом, Lost Model Beacon
- [ ] Крафт и поломка на части, навык даёт описания деталей
- [ ] Износ и цвет снаряжения и дрона на рюкзаке
- [ ] Винты моделера в виде из очков (с прозрачностью)
- [ ] Покачивание дрона на рюкзаке
- [ ] Свои иконки вещей
- [ ] Из списка перед публикацией: [docs/before-publishing.md](docs/before-publishing.md)
