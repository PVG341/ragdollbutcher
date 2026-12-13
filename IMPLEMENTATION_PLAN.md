# Ragdoll Butcher — Implementation Plan (NeoForge 1.21.1)

Lộ trình triển khai chia theo các cột mốc (Milestone) tăng dần, mỗi mốc đều phải biên dịch sạch (`./gradlew compileJava`) và kiểm chứng hành vi rõ ràng trước khi sang mốc kế tiếp.

---

## Milestone M0 — Project Scaffold & Core Contracts *(Completed in Initial Setup)*
- Dựng cấu trúc Gradle độc lập với **NeoForge 1.21.1** (`ModDevGradle`) và **Parchment 1.21.1**.
- Khai báo dependency bắt buộc `Ragdollified` (`1.21.1 NeoForge`) qua Modrinth Maven và cấu hình soft-compat trong `neoforge.mods.toml`.
- Tạo `DESIGN.md`, `IMPLEMENTATION_PLAN.md`, `.gitignore`, `pack.mcmeta`.
- Dựng khung mã nguồn Java tối thiểu biên dịch sạch:
  - `RagdollButcher` entrypoint & registry (`ModBlocks`, `ModBlockEntities`, `ModItems`, `ModEntities`, `ModMenus`, `ModCreativeTabs`, `ModTags`).
  - `RagdollButcherConfig` (`COMMON_SPEC` + `CLIENT_SPEC`).
  - `SizeTier` & `ButcherProfile` (Mojang `Codec`) + `ButcherProfileManager` (`SimpleJsonResourceReloadListener`).
  - `ModKeyBindings` (2 unbound `KeyMapping`s: Drag Corpse, Carry Corpse) & `ClientSetup`.
  - `CompatLoader` & `RagdollifiedBridge` stub.
  - Ngôn ngữ `en_us.json` / `vi_vn.json`, Item Tags (`butcher_knives`, `butcher_only`), và 4 profile mẫu (`cow`, `sniffer`, `warden`, `ender_dragon`).
- Kiểm chứng `./gradlew compileJava`, `./gradlew build`, và đối chiếu chữ ký Public API trong bản jar `Ragdollified` 1.21.1.

---

## Milestone M1 — `CorpseEntity`, Death Interception & `RagdollifiedBridge` *(Completed)*
- Hoàn thiện `CorpseEntity` (`CorpseState`, `SynchedEntityData`, `SimpleContainer` 18 ô + `butcherDrops` NBT, dynamic `SizeTier` dimensions, portal transport, tạm dừng timer trên `TABLE`/`HOOK`, lưu & đồng bộ `SavedPose` tương đối của từng bộ phận qua chunk reload/restart/portal).
- Hoàn thiện `RagdollifiedBridge` (server/common `canHaveRagdoll`, `getPhysicsDistance`, `stopRagdoll`, `isStreamOwner`) & `RagdollifiedClientBridge` (adopt ragdoll lúc chết với `setPersistent(true)` + fallback spawn dummy `LivingEntity` áp dụng ngay `ClientRagdollManager.enqueueAuthoritativeState` để giữ nguyên tư thế ngã + xóa ragdoll khi ở trạng thái tĩnh + `CorpsePositionSyncPayload` C2S).
- Hoàn thiện `CorpseDeathHandler` (`LivingDropsEvent` LOWEST cho `playerKillOnly`, giữ nguyên Boss events, tách loot qua `#ragdollbutcher:butcher_only`, hỗ trợ `field_loot_table`, fallback vanilla drop an toàn, `enforceAreaCap` theo `maxCorpsesPerArea`).

---

## Milestone M2 — Compact Loot UI (`CorpseLootMenu` & `CorpseLootScreen`) *(Completed)*
- Đăng ký `ModMenus.CORPSE_LOOT` (`CorpseLootMenu`: 18 ô `TakeOnlySlot` chỉ chứa đồ không phải thịt + player inventory + `BUTTON_LOOT_ALL`).
- `CorpseLootScreen`: Giao diện 2 hàng gọn theo `generic_54.png`, nút **Lấy nhanh / Loot All**, footer hiển thị kích cỡ, thời gian despawn (hoặc trạng thái bảo quản) và nhắc số nhát xẻ thịt còn lại.
- `CorpseClientInputHandler` + `CorpseInteractPayload`: Hỗ trợ chuột phải vào bất kỳ bộ phận nào của ragdoll (`RagdollifiedApi.raycast`) để mở Loot UI; cầm dao có tag `#ragdollbutcher:butcher_knives` hiển thị sẵn sàng xẻ cho M3.

---

## Milestone M3 — In-World Field Butchering (Tầng 1) *(Completed)*
- Siết tầm tương tác xác xuống gần ~1–2 block (`RagdollButcherConfig.CORPSE_INTERACTION_RANGE` + offset nhỏ cho mob `LARGE`/`COLOSSAL`) thống nhất giữa `CorpseClientTargeting`, `CorpseClientInputHandler`, `CorpseEntity.isWithinReach` và `CorpseLootMenu.isWithinMenuReach`.
- `CorpseEntity` & `CorpseInteractPayload`: Xẻ thịt trực tiếp bằng dao có tag (`#ragdollbutcher:butcher_knives` / `profile.toolTag()`) với nhịp `10` ticks/nhát, tách dần thịt/da rơi tại vị trí vết cắt, trừ độ bền dao, particle máu theo `blood_color` trong `ButcherProfile`, âm thanh cắt thịt, xương thưởng cơ bản cho mob to/boss chưa có thịt riêng, và tự rớt đồ chưa loot trong `lootInventory` rồi `discard()` ở nhát cuối.
- `CorpseHudOverlay` (`RegisterGuiLayersEvent` trên `VanillaGuiLayers.CROSSHAIR`): Thanh tiến trình xẻ thịt khi cầm dao hoặc tóm tắt túi đồ/nhát xẻ khi nhắm vào xác trong tầm với.

---

## Milestone M4 — `ModularButcherTableBlock` & `MeatHookBlock` (Tầng 2) *(Completed)*
- `ModularButcherTableBlock`, `ButcherTableBlockEntity`, `ButcherTableCluster` & `CorpseStationHelper`:
  - Blockstate multipart tự động nối mặt bàn liền mạch theo 4 hướng và ẩn chân góc trong khi đặt ghép (`1x1`, `2x1`/`2x2`, `3x3`, `5x5+`).
  - Thuật toán BFS flood-fill kiểm tra hình chữ nhật trống khớp với `minTableWidth` × `minTableLength` theo `ButcherProfile`/`SizeTier`.
  - Gỡ physics body (`0%` physics CPU), tạm dừng `despawnTicks`, chuyển click/dao từ mọi ô bàn về xác đang đặt, và tháo xác an toàn khi đập vỡ bất kỳ ô bàn nào.
- `MeatHookBlock` & `MeatHookBlockEntity`:
  - Chỉ nhận `SMALL` & `MEDIUM` (`canHang == true`) kèm kiểm tra khoảng trống phía dưới; từ chối `LARGE` / `COLOSSAL` kèm thông báo dùng Bàn mổ mô-đun.
  - Render treo ngược đung đưa nhẹ (`CorpseEntityRenderer`), tạm dừng `despawnTicks`.
- `CorpseEntityRenderer` & Tầng 2 Bonus Yields *(M4 Polish Completed)*:
  - Hệ thống hiển thị **Hybrid**: Custom Carcass Model + 9 texture `64x64` cho động vật vanilla (`Cow`, `Mooshroom`, `Pig`, `Sheep` kèm `wool_coat` nhuộm màu, `Goat`, `Hoglin`, `Chicken`, `Rabbit`) treo ngược 2 chân sau kiểu lò mổ và biến đổi theo **3 giai đoạn xẻ** (*Nguyên vẹn → Lột da/Mở sườn → Khung xương*), kết hợp sửa phép xoay/neo móc và `hangPos` cho mob mod khác không xuyên block trần.
  - Xẻ thịt trên trạm ngay lập tức (không chờ ráo máu), nâng `stationBonusMultiplier` lên `2.0x` (làm tròn lên) kèm sàn thưởng cố định tối thiểu `+2` thịt & `+1` da/phụ phẩm chính, hỗ trợ `station_bonus_loot_table`, thưởng `Tallow` + `Bone`, và huy hiệu `[Thưởng trạm mổ]` trên `CorpseHudOverlay`.

---

## Milestone M5 — Movement Controls (`Drag`, `Carry`, `TowRope`) *(Completed)*
- `CorpseClientInputHandler` xử lý song song **Mouse-First** (`Shift + Click` ngắn kéo lê, giữ `carryHoldTicks` nhấc lên vai với thanh tiến trình HUD trên `CorpseHudOverlay`) và **Custom KeyMappings** (`Drag Corpse`, `Carry Corpse`) + config `allowShiftRightClickMove`, `enableWeightPenalty`, `allowTowRopeLargeCorpses`.
- `CorpseMovementManager` & `CorpseActionPayload`: điều phối Kéo lê (`DRAGGING`), Vác vai (`CARRIED`), áp dụng chậm di chuyển (`AttributeModifier` theo `weight`), tự ngắt dây khi đi quá xa, chuyển `CARRIED` qua cổng chiều không gian (`PlayerChangedDimensionEvent`), và tự thả xác an toàn khi logout/tử vong.
- `RagdollifiedClientBridge`: duy trì `RagdollifiedApi.beginDrag(...)` từng tick cho `DRAGGING`, đồng bộ vị trí `2 ticks/lần` về server, và lập chỉ mục `CARRIED` O(1).
- `CarriedCorpseLayer` (`EntityRenderersEvent.AddLayers` bám `PlayerModel.body`): render xác trên vai/lưng bằng Custom Model hoặc static dummy không xung đột Fresh Player Animations / EMF / ETF.
- `TowRopeItem`: buộc & kéo xác nặng (`LARGE`, `COLOSSAL`), render dây kéo (`RenderType.leash()`) nối từ xác đến tay người chơi.
- Đặt chính xác cái xác đang kéo/vác/buộc dây lên `ModularButcherTable` hoặc `MeatHook` (loại bỏ cơ chế tự hút xác gần nhất tạm thời).

---

## Milestone M6 — Soft-Compatibility Modules *(Completed)*
- **AstikorCarts Redux (`AstikorCartCompat` & `CorpseState.CART`):** Cho phép chất `CorpseEntity` (kể cả `LARGE` & `COLOSSAL`) lên Supply Cart / Animal Cart (`4 điểm`) và Hand Cart (`2 điểm`) ở trạng thái tĩnh (0% physics CPU, tạm dừng timer phân hủy), render đồng bộ theo vị trí & góc xoay khung xe, dỡ xác (`Shift + Chuột phải` tự nhấc lên vai với `SMALL`/`MEDIUM`), và mang qua cổng chiều không gian (`EntityTravelToDimensionEvent` + `EntityJoinLevelEvent`).
- **Farmer's Delight & Hands-On Delight:** Bổ sung thịt cắt FD (`farmersdelight:ham`...) vào `#ragdollbutcher:butcher_only`, thưởng `Ham` khi xẻ Heo/Hoglin trên Bàn/Móc, `Tallow` làm nhiên liệu nung (`furnace_fuels.json`) + chế tạo nến/đuốc + công thức Cutting Board sơ chế Xương/Da, và chuẩn hóa nhận diện `handson_delight`.
- **Jade (`RagdollButcherJadePlugin`):** `IWailaPlugin` hiển thị thông tin `CorpseEntity`, kích thước cụm & trạng thái `ModularButcherTableBlock`, `MeatHookBlock`, và sức chứa/danh sách xác trên xe `AstikorCarts`; tự gọn hóa bảng tĩnh của `CorpseHudOverlay` khi có Jade (`hideStaticHudWhenJadePresent`).
- **KubeJS:** Hoãn sang bản mở rộng sau theo lựa chọn giữ mod nhẹ/gọn (Datapack JSON đã đáp ứng thêm mob từ mod khác).

---

## Milestone M7 — Custom Assets, Survival Data, Tool Polish & Localization *(Completed)*
- Tạo 7 texture pixel-art `16x16` riêng thay thế hoàn toàn model mượn vanilla cho Dao Mổ (`butcher_knife`), Dây Kéo Xác (`tow_rope`), Mỡ Động Vật (`tallow`), Bàn Mổ Mô-đun (`butcher_table_top`, `butcher_table_side`, `butcher_table_leg`) và Móc Treo Thịt (`meat_hook_iron`).
- Chuyển `ButcherKnifeItem` sang lớp item riêng có chỉ số tấn công/tốc độ đánh, hỗ trợ sửa bằng Thỏi Sắt trên Đe, và tooltip hướng dẫn; gắn tag `#c:tools/knives` và `#c:tools/knife` để dùng chung trên Thớt cắt (Farmer's Delight / NeoForge Common Tags).
- Hoàn thiện dữ liệu Sinh tồn (`data/ragdollbutcher/`):
  - Loot table khi đập Bàn Mổ & Móc Treo (`loot_table/blocks/*.json`) và tag công cụ (`mineable/axe`, `mineable/pickaxe`).
  - Công thức chế tạo Sinh tồn (`butcher_knife`, `butcher_table`, `meat_hook`, `tow_rope`) tránh trùng công thức dao của Farmer's Delight.
  - Bổ sung 8 `ButcherProfile` vanilla mặc định (`pig`, `sheep`, `chicken`, `rabbit`, `goat`, `mooshroom`, `hoglin`, `ravager`) nâng tổng số profile lên 12.
- Hoàn thiện bản dịch `en_us.json` / `vi_vn.json`, kiểm tra cú pháp toàn bộ JSON tài nguyên và đóng gói jar sạch không cảnh báo.

---

## Milestone M8 — Post-M7 Bugfixes, Pit Hoist & KubeJS Compat *(Completed)*
- **Soft-compat KubeJS (1.21.1):** Plugin `RagdollButcherKubeJSPlugin` đăng ký qua `kubejs.plugins.txt` kèm lớp cách ly `KubeJSCompatBridge` (0 tham chiếu KubeJS khi không cài, `hasListeners()` fast-path). Hỗ trợ nhóm sự kiện `RagdollButcherEvents` trong `server_scripts`: `profiles` (`add`, `modify`, `addTag`, `remove`, `disableCorpse`), `corpseSpawn` (hủy được), `butcherStep` (hủy được) và `butcherComplete`.
- **Kéo xác vượt hố sâu 2 block:** Cơ chế nhấc hai giai đoạn trong `RagdollifiedClientBridge` (`pitHoistTicks >= 10` chuyển sang `RagdollifiedApi.beginDrag(..., Map<RagdollPart, Vec3>)` nâng thẳng qua miệng hố rồi trả về `DragEnd`), kết hợp mở rộng tầm chọn xác khi cầm `TowRopeItem`.
- **Sửa lỗi ghost/duplicate corpse hiếm gặp:** Dừng ragdoll gốc trên server qua `RagdollifiedBridge.stopRagdoll(...)` khi chuyển sang trạm/xe/vác, dùng sentinel `""` cho `DATA_MOB_TYPE` trước đồng bộ ban đầu, tăng `SOURCE_ADOPT_GRACE_TICKS = 20`, chặn trùng 2 ID (`sourceId` vs `corpseId`), hàng đợi chờ `remove` hoàn tất trước khi thả từ vai, và `RETIRED_RAGDOLL_IDS` quét dọn gói trễ.
- **Tự hủy nhanh xác rỗng:** Thêm `emptyCorpseLifetimeTicks` (`300` ticks = `15` giây) cho xác ngoài đất không có loot và không thể xẻ thịt (`clampEmptyFastDespawn()`), không áp dụng khi đang đặt trên trạm/xe hoặc đang di chuyển.

---

## Milestone M9 — Hands-On Delight / Diegesis & Cinematic Interactions Compat
### Phase 1 — Lightweight Conflict Guards, Tags & Handoff *(Completed)*
- Khai báo optional dependencies `diegesis` và `cinematic_interactions` trong `neoforge.mods.toml` và `CompatLoader`.
- Bổ sung item tags `farmersdelight:tools/knives` (cho `butcher_knife`), `handson_delight:dissolves` và `handson_delight:not_on_grill` (cho `tallow`).
- Thêm lớp cách ly [DiegesisCompatBridge.java](file:///d:/Download/mods/chill%20pack/RagdollButcher/src/main/java/com/ragdollbutcher/compat/diegesis/DiegesisCompatBridge.java), `DiegesisClientHooks` và `CinematicInteractionsCompat` để tự ẩn `CorpseHudOverlay` và tạm nhường quyền chuột/phím trong `CorpseClientInputHandler` khi người chơi đang mở trạm tương tác 3D của Diegesis / Hands-On Delight hoặc góc quay Cinematic Interactions.
- Tạo scene nền [butcher_table.json](file:///d:/Download/mods/chill%20pack/RagdollButcher/src/main/resources/assets/ragdollbutcher/diegesis/scenes/butcher_table.json) và tài liệu chuyển giao [HANDOFF.md](file:///d:/Download/mods/chill%20pack/RagdollButcher/HANDOFF.md).

### Phase 2 — Diegesis / Hands-On Delight 3D Table Carving *(Hoàn thành)*
- **Dependency:** `maven.modrinth:pyljrXOa:hnQSE0Sc` (`Diegesis 1.0.0-beta.26+1.21.1-neoforge`, `compileOnly` qua `diegesis_version` trong `gradle.properties`).
- **Config & Core Hooks:** Thêm `enableDiegesisButchering` (`RagdollButcherConfig`), `CorpseEntity#canBeCarvedWith(ItemStack)` / `resolveBloodColor()` / `carveFromStation(ServerPlayer, ItemStack, Vec3)`, và `ButcherTableBlockEntity#findMountedCorpse(Level)` hỗ trợ cả server lẫn client.
- **Station & Logic:** `ButcherTableStation` đăng ký `ModBlocks.BUTCHER_TABLE` với `Orientation.PLAYER`, chỉ mở khi không lén (`!isSecondaryUseActive()`), có xác gắn trên bàn (`remainingSteps > 0`), và người chơi cầm dao hợp lệ. `ButcherTableStationLogic` đồng bộ state sang client, xử lý `ACTION_CUT`, phát `EFFECT_CUT`, và tự đóng view sau `5` ticks (`~0.25s`) khi nhát cắt cuối hoàn thành.
- **3D Scene & Animation:** `assets/ragdollbutcher/diegesis/scenes/butcher_table.json` & `ground_corpse.json` (`hide_player: true`, `player.self: "hidden"`, `pos: [0, 0, 0]` trên `work`/`marks`/`knife_turn` để `moveTo` không cộng dồn vị trí, collider `surface` + `carcass`). `ButcherTableBehavior` chia sẻ cho cả Bàn mổ và Xác ngoài đất: tự căn tâm `work` & camera theo `SizeTier` / `tableSpan`, vẽ đường nét đứt phát sáng (`setShape(..., true)`), cho dao 3D lơ lửng bám con trỏ và tự snap vào vạch cắt để chém xuống + bắn hạt máu (`DiegesisParticles.DROPLET`).
- **M9 Phase 2.5 (Entity Station & Click Routing):**
  - Thêm `enableDiegesisGroundButchering` (`RagdollButcherConfig`), `CorpseEntity#carveFromDiegesis(...)`, và `GroundCorpseStation` / `GroundCorpseStationLogic` (`.entity(ModEntities.CORPSE)`, `.leaveWhenHurt()`) chạy tự động khi cài `Diegesis 1.0.0-beta.26+`, đồng thời kiểm tra runtime (`ButcherTableStation.supportsEntityStations()`) để giữ tương thích hoàn toàn với `Diegesis 1.0.0-beta.24` (tự fallback xẻ nhanh có vung tay góc nhìn thứ nhất).
  - Sửa `CorpseClientInputHandler` gọi `DiegesisCompatBridge.tryOpenButcherTableClient(...)` / `tryOpenGroundCorpseClient(...)` ngay khi click trúng hitbox xác trên bàn hoặc ngoài đất, và bật `event.setSwingHand(true)` cho fallback xẻ thịt ngoài Diegesis.
- **Planned Next:** Cinematic Interactions deep animation integration (khi cần).

---

## Verified Ragdollified 1.21.1 API Notes (`1.1.1-RELEASE`, Modrinth ID `k5ZIe6El`)
Kiểm tra trực tiếp bằng `javap` trên artifact `ragdollified-k5ZIe6El.jar` (`ragdollified-1.21.1-1.1.1-RELEASE.jar`):

- **`com.raiiiden.ragdollified.api.RagdollifiedApi` (Client):**
  - Spawning & Lifecycle: `spawn(LivingEntity)`, `spawn(LivingEntity, SpawnOptions)`, `remove(int)`, `remove(Entity)`, `getHandle(int)`, `getHandle(Entity)`, `hasRagdoll(int)`, `hasRagdoll(Entity)`, `getRagdollIds()`.
  - Entity Visibility & Physics Control: `setEntityHidden(...)`, `isEntityHidden(...)`, `beginDrag(int/Entity, RagdollPart, Vec3)`, `beginDrag(..., Map<RagdollPart, Vec3>)`, `beginDrag(..., DragEnd, DragTarget)`, `flail(...)`, `stopFlail(int)`.
  - State & Targeting: `getState(int)` / `getState(Entity)` trả về `Optional<RagdollState>` (`entityId()`, `torsoPosition()`, `partPositions()`, `settled()`, `frozen()`, `ageTicks()`); `raycast(Vec3, Vec3)` / `raycast(Vec3, Vec3, IntPredicate)` trả về `Optional<RagdollHit>`.
  - Listeners: `addCollisionListener(...)`, `removeCollisionListener(...)`, `addSettleListener(...)`, `removeSettleListener(...)`, `setSettleDeadlineTicks(int)`.
- **`com.raiiiden.ragdollified.api.RagdollHandle` (Client):**
  - `entityId()`, `exists()`, `getState()`, `setPersistent(boolean)`, `isPersistent()`, `restartDeathLifetime()`, `remove()`, `beginDrag(...)`, `attachCamera(...)`, `detachCamera()`.
- **`com.raiiiden.ragdollified.api.RagdollifiedServerApi` (Server/Common):**
  - `stopRagdoll(int)`, `isStreamOwner(ServerPlayer, int)`, `getPhysicsDistance()`, `addImpulseListener(...)`, `removeImpulseListener(...)`, `dispatchImpulse(...)`, `addSeveredPartProvider(...)`, `supportsAmputation(...)`, `spawnDetachedLimb(...)`, `severRagdollPart(...)`, `nextLimbId()`.
- **Khác biệt so với nhánh `1.20.1` (`1.2.0`):**
  - Bản `1.1.1-RELEASE` trên 1.21.1 NeoForge **chưa có** `RagdollifiedApi.park(...)`, `unpark(...)`, `isParked(...)`, `applyRestingPose(...)`, `worldPose(...)`, `RagdollifiedServerApi.isLiveRagdoll(int)`, và `SpawnOptions.severedMask(...)`.
  - Bù lại, `ClientRagdoll` đã tự động chạy `freezeBodies()` khi xác nằm yên (`RagdollState.settled()` / `RagdollState.frozen()`), và các trạng thái tĩnh (`TABLE`, `HOOK`, `CART`, `CARRIED`) dùng `remove(entityId)` + custom pose rendering để giữ 0% physics CPU cho đến khi Ragdollified `1.2.0+` ra mắt trên 1.21.1.
