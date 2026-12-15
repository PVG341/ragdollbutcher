# Ragdoll Butcher — Nhật ký Tiến trình Phát triển (NeoForge 1.21.1)

> Tài liệu này ghi lại lịch sử các phiên bản, tính năng, bản vá và kết quả kiểm chứng của project **Ragdoll Butcher**. **Sau mỗi lần cập nhật code/tính năng/bản vá, cần bổ sung một mục mới lên đầu phần Lịch sử Cập nhật.**

---

## Tổng quan Trạng thái Hiện tại

- **Project:** `Ragdoll Butcher` (`mod_id: ragdollbutcher`)
- **Môi trường:** Minecraft `1.21.1` · NeoForge `21.1.268` (`ModDevGradle 2.0.150`) · Java `21` · Gradle `8.10.2`
- **Phiên bản hiện tại:** `1.2.0` *(đã kiểm thử thành công trong game, Tag `v1.2.0` trên nhánh `main`)*
  - **Git (local/remote):** Nhánh `main`, tag `v1.2.0` (đã push lên `https://github.com/PVG341/ragdollbutcher.git`).
  - **JAR mới nhất đã build:** `build/libs/ragdollbutcher-1.2.0.jar` (`419,940` bytes).
- **Knowledge Graph:** `graphify-out/` (`866` nodes, `2082` edges, `29` communities — cập nhật không tốn API bằng `graphify update .`).
- **Thư mục tham chiếu chỉ đọc (KHÔNG sửa):** `d:\Download\mods\chill pack\Ragdollified-main`.

---

## Lịch sử Cập nhật & Phát hành

### `v1.2.0` — 2026-12-15 *(Tag `v1.2.0`, đã push GitHub)*
**Cấu hình trong game (In-Game Config GUI), Tương thích Mob Mod / Naturalist 2.0.7 & Đồng bộ cây `ModelPart` nhân bản**

- **Vá lỗi rụng đầu (`awake`) & mất bờm Sư tử đực trên cây `ModelPart` nhân bản (`Ragdollified 1.2.2`, 2026-12-15):**
  - *Nguyên nhân gốc:* Ở Ragdollified `1.2.2`, `GenericRigExtractor.roots()` sao chép toàn bộ cây `ModelPart` bằng `ModelSnapshot.copy()` (giữ lại `copy.skipDraw = orig.skipDraw` và `copy.visible = orig.visible` tại lúc đo). Do đó `awake.skipDraw = true` bị đóng băng vĩnh viễn trong `Rig` (làm đầu không được vẽ khi `ModelPart.render()` chạy), còn `mane.visible` từ `CorpseEntity` chỉ cập nhật trên model sống chứ không lan sang bản clone trong `Rig.renderParts()`.
  - Thêm client mixin `ModelPartAccessor` (`@Accessor("cubes")`, `@Accessor("children")` trong mảng `"client"` của `ragdollbutcher.mixins.json`) và thay `ClientRagdollRenderer.cubeBoxCenter`/`cubeBoxHalfExtents` bằng `computeOwnCubeBounds` trong `GenericModelVisibilityHelper` để đo AABB cục bộ không chạm cache tĩnh của Ragdollified.
  - Cập nhật `GenericRigExtractorMixin` (`@At("RETURN")`) truyền `entity` và `cir.getReturnValue()` vào `GenericModelVisibilityHelper#restoreAfterRigMeasurement` để khôi phục `skipDraw = false` trên cả `ModelPart` sống lẫn `ModelPart` đã clone thuộc `Rig`.
  - Bổ sung hệ thống ghép cặp cấu trúc `PartPair(live, cloned)` (`buildRigPairs` chấm điểm mọi model thuộc renderer gồm cả `adultModel`/`babyModel`, duyệt đệ quy cây con và fallback phản xạ `ClientRagdoll#getGenericRig` tương thích ngược cả Ragdollified `1.1.1` lẫn `1.2.2`), đồng bộ trực tiếp `pair.cloned.visible = pair.live.visible` trong `prepareForGenericRender`.
  - Bổ sung tra cứu fallback `CorpseEntity` theo `getSourceRagdollId()` trong `RagdollifiedClientBridge#getCorpseIdForRagdoll` để tránh hụt dummy ở khung hình đầu tiên.

- **Giao diện cấu hình trong game (`Mods -> Ragdoll Butcher -> Config`):**
  - Tạo `ClientConfigScreenRegistrar` đăng ký `IConfigScreenFactory` (`ConfigurationScreen::new`) chỉ ở phía `Dist.CLIENT`, gọi từ `RagdollButcher` qua `FMLEnvironment.dist == Dist.CLIENT` (giữ class chính an toàn trên dedicated server).
  - Cho `RagdollButcherConfig.CarvingAnimationProvider` triển khai `TranslatableEnum` để hiển thị tên chế độ hoạt ảnh xẻ thịt thân thiện.
  - Bổ sung dịch thuật đầy đủ cả tiếng Anh (`en_us.json`) và tiếng Việt (`vi_vn.json`) cùng tooltip giải thích cho 2 file `common`/`client`, 6 nhóm mục, 21 tùy chọn và 4 giá trị enum.
- **Hỗ trợ Mob Mod & Ragdoll vật lý `GENERIC`:**
  - Thêm 2 tùy chọn trong `RagdollButcherConfig` nhóm `spawning`: `allowModdedMobsWithoutBuiltInRagdoll` (mặc định `true`) và `enableGenericModdedRagdolls` (mặc định `true`).
  - Cập nhật `CorpseDeathHandler#shouldCreateCorpse` để cho phép mob từ mod (như Naturalist) spawn `CorpseEntity` khi chưa có khung ragdoll mặc định của Ragdollified.
  - Tạo client-only `ClientMobModelHelperMixin` (khai báo trong mảng `"client"` của `ragdollbutcher.mixins.json`, `remap = false`) tiêm cuối `ClientMobModelHelper#getActualModelType` để tự động đo và bật `MobModelHelper.ModelType.GENERIC` qua `GenericRigExtractor.canExtract` cho mob mod hợp lệ ngay cả khi `enableGenericMobRagdolls` trong config Ragdollified đang tắt.
- **Cơ chế Fallback Xác Nằm Tĩnh (Static Ground Corpse Fallback):**
  - Bổ sung `RagdollifiedClientBridge#usesStaticGroundFallback`, `canHaveClientPhysicsRagdoll`, `updateStaticGroundFallback`, và `findWalkableSurfaceY` để xác nằm tĩnh vẫn hiển thị, kéo lê, vượt hố 2 block, dùng Dây Kéo và chạm đất ngay lập tức nếu một mob không đo được xương (hoặc khi người chơi tắt `enableGenericModdedRagdolls`).
  - Bổ sung `CarcassRenderHelper#renderOnGround` (dùng chung helper `renderLyingCustomModel` với `renderOnTable`) và nhánh render `usesPhysicsRagdoll()` trong `CorpseEntityRenderer`.
- **Sửa lỗi bộ phận phụ, đầu tách rời & mất bờm trên Ragdoll `GENERIC` (2026-12-15):**
  - Tạo [GenericModelVisibilityHelper.java](src/main/java/com/ragdollbutcher/client/GenericModelVisibilityHelper.java) cùng 2 client-only Mixin: `GenericRigExtractorMixin` (`GenericRigExtractor#measure` `@At("HEAD")` + `@At("RETURN")`, `remap = false`) và `ClientRagdollRendererMixin` (`ClientRagdollRenderer#renderGeneric` `@At("HEAD")`, `remap = false`, khai báo trong mảng `"client"` của `ragdollbutcher.mixins.json`).
  - Trước khi đo khung xương `GENERIC`, helper tạo bản thể trưởng thành mặc định sạch, gọi `setupAnim` rồi `resetPose` trên toàn bộ model của renderer (`collectRendererModels`, bao phủ cả `adultModel` và `babyModel` của `NaturalistMobRenderer`), đồng thời tạm đặt `part.skipDraw = true` cho các sub-part có tâm pivot lệch xa AABB > `8px` (`markDetachedPivotChildren`, khôi phục ở `@At("RETURN")`) để gộp cứng đầu `awake` của Sư tử về chung khớp `neck` cùng mõm, hàm và tai thay vì rụng rời xuống đất.
  - Trước khi render ragdoll `GENERIC`, helper chạy `setupAnim` bằng đúng dummy NBT (`appearanceTag`) của xác trên toàn bộ `collectRendererModels(living)` (rồi đảm bảo các phần gốc trong `rig.renderParts()` vẫn hiển thị), giữ nguyên bờm `mane` cho Sư tử đực, ẩn các phần dư từ mob sống xung quanh; đồng thời gia cố `CorpseEntityRenderer#getOrCreateDummy` không cache dummy thiếu `appearanceTag` và gọi `GenericModelVisibilityHelper.clearCache()` trong `RagdollifiedClientBridge#clearAll`.
- **Gói Datapack tương thích Naturalist 2.0.7 (`naturalist`):**
  - Tạo `corpse_denylist.json` loại bỏ 10 sinh vật tí hon / côn trùng / phụ phẩm (`ant`, `butterfly`, `caterpillar`, `dragonfly`, `firefly`, `snail`, `jellyfish`, `giant_isopod`, `starfish`, `lizard_tail` với `"required": false`).
  - Mở rộng `butcher_only.json` với 29 item thịt/hải sản/da/lông/mỡ của Naturalist (`"required": false`).
  - Tạo 6 loot table xẻ thịt có điều kiện `neoforge:mod_loaded` (`naturalist`) dưới `loot_table/butcher/` (`naturalist_predator_meat`, `naturalist_reptile_meat`, `naturalist_large_game_meat`, `naturalist_shark_meat`, `naturalist_whale_meat`, `naturalist_small_game_meat`) cho các thú lớn/bò sát/cá lớn vốn thiếu thịt ở mod gốc.
  - Tạo 21 file `ButcherProfile` riêng cho các loài tiêu biểu của Naturalist (`whale` `4x4`, `mammoth`/`elephant`/`rhino` `3x3`, `giraffe`/`hippo`/`great_white_shark` `3x2`, `alligator`/`bear`/`black_bear`/`lion`/`tiger`/`ostrich` `2x2`, cùng 6 loài `medium` và 2 loài `small`; 17 loài nhỏ còn lại tự phân giải qua `defaultFor` + `#butcher_only`).
- **Kiểm chứng:**
  - Kiểm tra cú pháp toàn bộ `44` tệp JSON (`json.load`): hợp lệ 100%.
  - Build Gradle mới nhất (`.\gradlew.bat build`): `BUILD SUCCESSFUL in 33s`, xuất `build/libs/ragdollbutcher-1.2.0.jar` (`419,940` bytes, chứa đủ `GenericModelVisibilityHelper`, `ModelPartAccessor` cùng 5 client mixins trong `ragdollbutcher.mixins.json`, `ClientConfigScreenRegistrar`, `21` profile và `6` loot table Naturalist).
  - Kiểm tra `javap -v`: `0` tham chiếu `ConfigurationScreen`/`IConfigScreenFactory` trong `RagdollButcher.class`; `0` tham chiếu `com/crispytwig/naturalist`, `dev/dyslexic/cinematic`, `com/pockyl/diegesis`, `dev/latvian`, `snownee/jade` trong `GenericModelVisibilityHelper`, `GenericRigExtractorMixin`, `ClientRagdollRendererMixin`, `ModelPartAccessor`, `RagdollifiedClientBridge`, `RagdollButcher`; `0` tham chiếu `cubeBoxCenter`/`cubeBoxHalfExtents` trong `GenericModelVisibilityHelper`.
  - Cập nhật Graphify (`graphify update .`): `866` nodes, `2082` edges, `29` communities.

---

### `v1.1.0` — 2026-12-14 (Commit `488f08d`, Tag `v1.1.0`)
**Cinematic Interactions Compat, Camera Mixin & Knife Polish**

- **Tích hợp mềm Cinematic Interactions (`modId = "cinematic"`):**
  - Hỗ trợ cả bản `0.18.2` (fallback nội bộ) lẫn `0.18.12+` (qua `AddonStations`/`AddonScenes` với `CinematicStationRegistrar`, `CinematicClientHooks`, `CinematicButcherTableScene`, `CinematicMeatHookScene` và `CinematicSceneProbe` an toàn khi class Add-on API chưa tồn tại).
  - Hỗ trợ đầy đủ 3 chế độ xẻ thịt: Xẻ tự do trên đất (`GROUND`), Bàn mổ mô-đun (`TABLE`), và Móc treo thịt (`HOOK`).
  - Bổ sung config `carvingAnimationProvider` (`AUTO | CINEMATIC | DIEGESIS | VANILLA`) và `enableCinematicGroundButchering` trong `RagdollButcherConfig`.
  - Bổ sung `ButcherStationMenu`, `ButcherStationScreen`, `StationCarvePayload`, và trạng thái `OCCUPIED` cho `ModularButcherTableBlock` & `MeatHookBlock`.
- **Sửa camera bằng client-only Mixin:**
  - Thêm `CameraMixin` (`ragdollbutcher.mixins.json`, chỉ nằm trong mảng `"client"`, đăng ký qua `[[mixins]]` trong `neoforge.mods.toml`, gỡ bỏ `accesstransformer.cfg` cũ).
  - Tiêm tại `Camera#setup` (`TAIL`) gọi `CinematicGroundCarvingController.computeCameraPose(...)` để tránh việc vanilla ghi đè `setPosition` sau `ViewportEvent.ComputeCameraAngles`.
  - Neo vị trí camera trực tiếp theo `cutCenter`, tính góc nhìn động (`computeLookYaw`/`computeLookPitch`) khóa tâm vào điểm cắt và kiểm tra/né vật cản bằng `ClipContext.Block.VISUAL`.
- **Sửa tương thích & hiển thị lúc xẻ thịt:**
  - Chặn Diegesis cướp thao tác chuột phải khi provider đang là `CINEMATIC` hoặc `VANILLA` bằng `CompatLoader.useDiegesisCarving()` ở đầu `ButcherTableStation#opens` và `GroundCorpseStation#opens`.
  - Bổ sung `RagdollifiedClientBridge#getLiveGroundBounds` và `computeGroundSurfaceY` để nâng đường cắt lên trên bề mặt ragdoll đang ở tư thế đứng hoặc ngồi; thêm viền tối tương phản (`0xB816100C`) cho đường cắt nét đứt trong `CinematicCarvingRenderer`.
  - Sửa tầm với `CorpseEntity` cho xác treo trên `MeatHook`, tinh gọn cánh tay 3D + góc cầm dao (`canonicalizeRightHandCutDir`, `computeRightGripWrist`).
  - Lật đối xứng chéo sprite `assets/ragdollbutcher/textures/item/butcher_knife.png` (`(x, y) -> (15 - y, 15 - x)`) cho khớp chuẩn `minecraft:item/handheld` (mép lưỡi sáng phía trên-trái).
- **Công cụ & Kiểm chứng:**
  - Thiết lập Graphify cho project (`.agents/rules/graphify.md`, `graphify-out/`).
  - Build Gradle (`.\gradlew.bat compileJava build --no-daemon --warning-mode all`): `BUILD SUCCESSFUL`, xuất `build/libs/ragdollbutcher-1.1.0.jar`.
  - Kiểm tra `javap -v`: `0` tham chiếu `dev/dyslexic/cinematic` và `com/pockyl/diegesis` trong các lớp core, bridge và `CameraMixin`; `0` tham chiếu `AddonStations`/`AddonScenes` trong `CinematicSceneProbe`.
  - Người dùng đã kiểm thử thực tế trong game và xác nhận khắc phục triệt để các lỗi.

---

### `v1.0.0` — 2026-12-13 (Commit `7e79335`, Tag `v1.0.0`, đã push GitHub)
**Core Gameplay (M0–M8) + Diegesis / Hands-On Delight 3D Carving (M9 Phase 1–2.5)**

- **M0–M4 (+ M4 Polish):**
  - Lõi `CorpseEntity`, tách loot và thịt qua `LivingDropsEvent`, lưu/khôi phục tư thế từng bộ phận Ragdollified tương đối qua reload/portal, Giao diện Loot gọn (`CorpseLootMenu`/`CorpseLootScreen`), siết tầm tương tác xác (`1–2` block).
  - Xẻ thịt trực tiếp ngoài đất (Tầng 1) + thanh HUD tiến trình (`CorpseHudOverlay`), Bàn mổ mô-đun (`ModularButcherTableBlock` tự ghép `1x1`–`5x5+`) & Móc treo thịt (`MeatHookBlock`) cho Tầng 2 (`2.0x` sản lượng + tối thiểu `+2` thịt / `+1` da + `Tallow`/`Bone`).
  - Hybrid Carcass Renderer (`QuadrupedCarcassModel`, `SmallCarcassModel`, 9 texture `64x64`, 3 giai đoạn xẻ thịt).
- **M5:** Điều khiển `Shift + Click` kéo lê, `Shift + Hold` vác vai, `ModKeyBindings`, `TowRopeItem`, `CarriedCorpseLayer` gắn `PlayerModel.body` (tương thích Fresh Player Animations), đặt chính xác xác lên bàn/móc.
- **M6:** Soft-compat `AstikorCarts Redux` (`CorpseState.CART`), `Farmer's Delight` (`ham`, nhiên liệu `tallow`, công thức Cutting Board), và `Jade` (`RagdollButcherJadePlugin`).
- **M7:** 7 texture `16x16` riêng, `ButcherKnifeItem`, loot table block, mineable tags, công thức Sinh tồn, 12 `ButcherProfile` mặc định, song ngữ `en_us`/`vi_vn`.
- **M8:** Soft-compat `KubeJS` (`2101.7.2`, nhóm sự kiện `RagdollButcherEvents`), kéo xác vượt hố sâu 2 block (`RagdollifiedClientBridge`), sửa lỗi ghost/duplicate ragdoll, tự hủy nhanh `15s` (`300` ticks) cho xác rỗng.
- **M9 Phase 1–2.5 (Diegesis / Hands-On Delight):** Hỗ trợ `Diegesis 1.0.0-beta.24` (Bàn mổ) và `1.0.0-beta.26+` (Entity Station cho xác ngoài đất), căn chuẩn dao 3D trùng đường cắt nét đứt trên `ButcherTableBehavior`.

---

## Quy tắc Bắt buộc (Invariants)

1. **Cách ly Classloader:** Tuyệt đối không để core/bridge/mixin chứa tham chiếu bytecode trực tiếp tới mod tùy chọn (`dev.dyslexic.cinematic.*`, `com.pockyl.diegesis.*`, `dev.latvian.*`, `snownee.jade.*`). Kiểm tra lại bằng `javap -v` sau khi chạm tới `compat/*` hoặc `mixin/*`.
2. **Client-only Mixins:** Các mixin client như `CameraMixin` chỉ được khai báo trong mảng `"client"` của `src/main/resources/ragdollbutcher.mixins.json`.
3. **Không sửa tham chiếu:** Không thay đổi bất kỳ tệp nào trong `d:\Download\mods\chill pack\Ragdollified-main`.
4. **Cập nhật sau mỗi lần chỉnh sửa:** Cập nhật `PROGRESS.md` (thêm mục mới lên đầu phần Lịch sử Cập nhật) và chạy `graphify update .` khi sửa mã nguồn.

---

## Mẫu ghi mục mới

```markdown
### `vX.Y.Z` (hoặc `Unreleased`) — YYYY-MM-DD
**Tóm tắt ngắn gọn nội dung cập nhật**

- **Thay đổi:**
  - Mô tả thay đổi chính và các tệp/module liên quan.
- **Kiểm chứng:**
  - Kết quả build (`.\gradlew.bat compileJava build`), kiểm tra bytecode (`javap -v` nếu có), và trạng thái test trong game / Git.
```
