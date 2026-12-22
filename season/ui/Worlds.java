package dev.afterglow.ui;

/** Player-facing world names, one table for the hub, the flight HUD and the radar page.
 *  Planet names follow the design drafts: 铜绿星 VERDIGRIS, 朱砂星 CINNABAR, 暮林星 GLOAM. */
final class Worlds {
    private Worlds(){}
    static String name(String dimension){
        return switch(dimension){
            case "minecraft:overworld"->"主世界";
            case "minecraft:the_nether"->"下界";
            case "minecraft:the_end"->"末地";
            case "rocketnautics:deep_space"->"深空";
            case "rocketnautics:moon"->"月球";
            case "afterglow:verdigris"->"铜绿星";
            case "afterglow:cinnabar"->"朱砂星";
            case "twilightforest:twilight_forest"->"暮林星";
            default->dimension.substring(dimension.indexOf(':')+1).replace('_',' ');
        };
    }
}
