package qwq.qingyi.annihilationblade.client.mixin;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qwq.qingyi.annihilationblade.client.render.CustomTooltipDispatcher;
import qwq.qingyi.annihilationblade.client.render.GuiGraphicsExtractorAccess;
import qwq.qingyi.annihilationblade.render_engine.EngineHookRegistry;

/**
 * 26.1.2 {@link GuiGraphicsExtractor} 统一渲染钩子：
 * <ul>
 *   <li>拦截 6 参 {@code item(...)} 的头尾，经 {@link EngineHookRegistry} 派发圣物级 GUI 光环 Underlay / Overlay；</li>
 *   <li>拦截原版 {@link ItemStack} Tooltip 以及底层 {@code setTooltipForNextFrameInternal} / {@code tooltip} 入口，
 *       完整兼容容器、JEI、EMI 及第三方模组自定义组件 Tooltip 路径。</li>
 * </ul>
 */
@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsExtractorMixin implements GuiGraphicsExtractorAccess {
    @Shadow
    @Nullable
    private Runnable deferredTooltip;

    @Override
    public void annihilationbladeex$setDeferredTooltip(Runnable runnable) {
        this.deferredTooltip = runnable;
    }

    @Inject(
            method = "item(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;III)V",
            at = @At("HEAD")
    )
    private void annihilationbladeex$renderGuiHaloUnderlay(
            @Nullable LivingEntity entity,
            @Nullable Level level,
            ItemStack stack,
            int x,
            int y,
            int seed,
            CallbackInfo ci
    ) {
        EngineHookRegistry.renderGuiHaloUnderlay(
                (GuiGraphicsExtractor) (Object) this,
                entity,
                level,
                stack,
                x,
                y,
                0
        );
    }

    @Inject(
            method = "item(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;III)V",
            at = @At("RETURN")
    )
    private void annihilationbladeex$renderGuiHaloOverlay(
            @Nullable LivingEntity entity,
            @Nullable Level level,
            ItemStack stack,
            int x,
            int y,
            int seed,
            CallbackInfo ci
    ) {
        EngineHookRegistry.renderGuiHaloOverlay(
                (GuiGraphicsExtractor) (Object) this,
                entity,
                level,
                stack,
                x,
                y,
                0
        );
    }

    @Inject(
            method = "setTooltipForNextFrame(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;II)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void annihilationbladeex$interceptItemTooltip(Font font, ItemStack stack, int x, int y, CallbackInfo ci) {
        if (stack != null && !stack.isEmpty()) {
            CustomTooltipDispatcher.onItemTooltipSeen(stack, x, y);
        }
        if (CustomTooltipDispatcher.scheduleTooltip((GuiGraphicsExtractor) (Object) this, font, stack, x, y)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "setTooltipForNextFrameInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;Lnet/minecraft/resources/Identifier;Z)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void annihilationbladeex$interceptComponentTooltipDeferred(
            Font font,
            List<ClientTooltipComponent> components,
            int x,
            int y,
            ClientTooltipPositioner positioner,
            @Nullable Identifier style,
            boolean replace,
            CallbackInfo ci
    ) {
        if (CustomTooltipDispatcher.tryInterceptComponentTooltip(
                (GuiGraphicsExtractor) (Object) this,
                font,
                components,
                x,
                y,
                true
        )) {
            ci.cancel();
        }
    }

    @Inject(
            method = "tooltip(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;Lnet/minecraft/resources/Identifier;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void annihilationbladeex$interceptComponentTooltipImmediate(
            Font font,
            List<ClientTooltipComponent> components,
            int x,
            int y,
            ClientTooltipPositioner positioner,
            @Nullable Identifier style,
            CallbackInfo ci
    ) {
        if (CustomTooltipDispatcher.tryInterceptComponentTooltip(
                (GuiGraphicsExtractor) (Object) this,
                font,
                components,
                x,
                y,
                false
        )) {
            ci.cancel();
        }
    }
}
