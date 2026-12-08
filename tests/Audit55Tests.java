package com.doxaiz.launcher;
/** Pure calculations only; Android UI and hardware are not exercised. */
public final class Audit55Tests {
  private static int n;
  private static void check(boolean v, String label) { if (!v) throw new AssertionError(label); n++; }
  public static void main(String[] args) {
    check(QuickShadeHelper.popupWidthForWindow(1080, 680)==680,"width max");
    check(QuickShadeHelper.popupWidthForWindow(200, 680)==176,"split-screen width");
    check(QuickShadeHelper.popupHeightForWindow(200)==164,"landscape height");
    check(QuickShadeHelper.shadeWidthForWindow(1200,960)==960,"wide shade is capped on tablets");
    check(QuickShadeHelper.shadeWidthForWindow(720,960)==720,"phone shade keeps full width");
    check(QuickShadeHelper.connectivityPanelHeightDp(680f)==108,"short screens use compact connectivity tiles");
    check(QuickShadeHelper.connectivityPanelHeightDp(750f)==116,"mid-size screens use tighter connectivity tiles");
    check(QuickShadeHelper.connectivityPanelHeightDp(900f)==124,"tall screens use compact connectivity tiles");
    check(QuickShadeHelper.quickTileHeightDp(680f)==50,"short screens use compact quick tiles");
    check(QuickShadeHelper.quickTileHeightDp(900f)==58,"tall screens keep compact quick tiles");
    check(QuickShadeHelper.shadePanelHeightForWindow(2000,600,1400)==1400,"floating panel respects max height");
    check(QuickShadeHelper.shadePanelHeightForWindow(800,600,1400)==688,"floating panel uses compact preferred height");
    check(QuickShadeHelper.shadePanelHeightForWindow(400,600,1400)==400,"floating panel fits short window");
    check(QuickShadeHelper.shadePanelHeightForWindow(0,600,1400)==1,"floating panel handles zero height");
    check(QuickShadeHelper.visibleModernTileCount(19,false)==8,"collapsed XOS center shows two rows of four");
    check(QuickShadeHelper.visibleModernTileCount(19,true)==19,"expanded XOS center exposes every tile");
    check(QuickShadeHelper.visibleModernTileCount(-1,false)==0,"tile count is clamped to nonnegative");
    check(QuickShadeHelper.popupWidthForWindow(0,0)==1,"zero width");
    check(QuickShadeHelper.popupHeightForWindow(0)==1,"zero height");
    for(int size=1; size<=3000; size++) {
      check(QuickShadeHelper.popupWidthForWindow(size,680)<=size,"width bound");
      check(QuickShadeHelper.popupHeightForWindow(size)<=size,"height bound");
    }
    check(SoundPanelHelper.volumeToPercent(2,2,10)==0,"minimum volume");
    check(SoundPanelHelper.volumeToPercent(6,2,10)==50,"middle volume");
    check(SoundPanelHelper.volumeToPercent(10,2,10)==100,"maximum volume");
    check(SoundPanelHelper.volumeToPercent(100,2,10)==100,"clamped volume");
    check(SoundPanelHelper.ratioToVolume(-1f,2,10)==2,"clamped ratio low");
    check(SoundPanelHelper.ratioToVolume(1.5f,2,10)==10,"clamped ratio high");
    check(SoundPanelHelper.ratioToVolume(.5f,2,10)==6,"middle ratio");
    System.out.println("AUDIT55_CALCULATION_TESTS="+n);
  }
}
