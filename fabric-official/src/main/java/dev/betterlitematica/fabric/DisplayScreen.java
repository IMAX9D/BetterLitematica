package dev.betterlitematica.fabric;

import net.minecraft.client.gui.screens.Screen;

final class DisplayScreen extends MenuScreen {

    @Override protected boolean isSettingsPage(){return true;}

    DisplayScreen(Screen parent,ProjectionController controller){super("显示","",parent,controller,true);}

    private static void toggle(MenuScreen page,SettingId id,String name,boolean value,int column,int row,Runnable change,Runnable save ){page.setting(id,page.button(name+"："+(value?"开":"关"),column,2,row,()->{change.run();save.run();},true,value));}

    @Override protected void buildMenu(){buildControls(this,controller,0,()->ClientUi.setScreen(minecraft,new LayerScreen(this,controller)),()->{controller.saveOptions();refresh();});}

    static void buildControls(MenuScreen page,ProjectionController controller,int row,Runnable layers,Runnable save){var s=controller.options().display;

        int left=page.cellX(1,2)+6, y=(row+6)*26;
        int titleWidth=55, axisWidth=14, gap=8;
        int width=(page.cellWidth(2)-6-titleWidth-2*axisWidth-gap)/2;
        page.caption("图标位置",left,y+4,titleWidth);
        for(int column=0;column<2;column++){
            boolean horizontal=column==0;
            SettingId id=horizontal?SettingId.DISPLAY_BADGE_X:SettingId.DISPLAY_BADGE_Y;
            int axisX=left+titleWidth+column*(axisWidth+width+gap);
            page.caption(horizontal?"X:":"Y:",axisX,y+4,axisWidth);
            var slider=new OverlayOpacitySlider(axisX+axisWidth,width,20,SettingHelp.require(id).label(),0,true,
                (horizontal?s.badgeXPercent:s.badgeYPercent)/100.0,value->{
                    int percent=(int)Math.round(value*100);
                    if(percent==(horizontal?s.badgeXPercent:s.badgeYPercent))return;
                    if(horizontal)s.badgeXPercent=percent;else s.badgeYPercent=percent;
                });
            page.previewBadgePosition(slider);
            slider.onCommit(controller::saveOptions);
            page.addBody(page.setting(id,slider),y);
        }
        page.setting(SettingId.DISPLAY_THEME,page.button("界面主题："+UiTheme.Palette.parse(s.uiTheme).label,0,2,row,()->{var next=UiTheme.Palette.parse(s.uiTheme).next();s.uiTheme=next.name();UiTheme.apply(next);save.run();},true,false));

        page.setting(SettingId.DISPLAY_ERROR_STYLE,page.button("错误样式："+switch(s.errorStyle){case OUTLINE->"轮廓";case FILLED->"填充";case BOTH->"轮廓与填充";},1,2,row,()->{s.errorStyle=PrinterSettings.HighlightStyle.values()[(s.errorStyle.ordinal()+1)%3];save.run();}));

        toggle(page,SettingId.DISPLAY_PROJECTION,"投影方块",s.projection,0,row+1,()->s.projection=!s.projection,save);page.setting(SettingId.DISPLAY_LAYERS,page.button("分层",1,2,row+1,layers));

        toggle(page,SettingId.DISPLAY_PLACEMENT_BOUNDS,"摆放边框",s.placementBounds,0,row+2,()->s.placementBounds=!s.placementBounds,save);toggle(page,SettingId.DISPLAY_REGION_BOUNDS,"子区域边框",s.regionBounds,1,row+2,()->s.regionBounds=!s.regionBounds,save);

        toggle(page,SettingId.DISPLAY_SELECTION_BOUNDS,"选区边框",controller.options().boxes,0,row+3,()->controller.options().boxes=!controller.options().boxes,save);toggle(page,SettingId.DISPLAY_ORIGINS,"原点",s.origins,1,row+3,()->s.origins=!s.origins,save);

        toggle(page,SettingId.DISPLAY_INFORMATION,"方块信息",s.information,0,row+4,()->s.information=!s.information,save);toggle(page,SettingId.DISPLAY_WORLD_INFORMATION,"实际方块信息",s.informationWorld,1,row+4,()->s.informationWorld=!s.informationWorld,save);

        toggle(page,SettingId.DISPLAY_STATES,"方块状态",s.informationStates,0,row+5,()->s.informationStates=!s.informationStates,save);
        toggle(page,SettingId.DISPLAY_RECOMMEND_STAND,"推荐站位",s.recommendStand,0,row+7,()->s.recommendStand=!s.recommendStand,save);
        toggle(page,SettingId.DISPLAY_NAVIGATION_DETAILS,"导航详情",s.navigationDetails,1,row+7,()->s.navigationDetails=!s.navigationDetails,save);

        page.setting(SettingId.DISPLAY_RENDER_BUDGET,page.button("投影显存："+DisplayOptions.renderBudgetLabel(s.renderBudget()),0,2,row+6,()->{s.renderBudgetGiB=s.nextRenderBudget();save.run();}));

        page.setting(SettingId.DISPLAY_BUILD_BUDGET,page.button("加载预算："+s.buildBudget()+" ms",1,2,row+5,()->{s.buildBudgetMs=s.nextBuildBudget();save.run();}));

    }

}
