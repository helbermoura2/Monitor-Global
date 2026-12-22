package top.monitorglobal.tv;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Grade generica de refletividade amostrada (tiles RainViewer).
 * Substitui a cobertura util do teste regional do radar antigo
 * apagado (ordem do Helber, 2026-12-22): celula real dentro do
 * escopo conta, fora do escopo nao, e grade invalida e recusada.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class RadarGridTest {
 @Test public void localReturnsUseActualCellsInsideScope(){
  InfraredPlan.Scope itauna=new InfraredPlan.Scope(
   "MG",-45.22,-20.66,-43.92,-19.49);
  RadarGrid grid=RadarGrid.sampledGrid(new double[]{-20.9,-20.3},
   new double[]{-44.8,-43.5},new float[]{30,35,25,Float.NaN});
  assertTrue(grid.hasLocalReturns(itauna));
  assertTrue(grid.hasEcho(itauna));
  assertFalse(grid.hasLocalReturns(new InfraredPlan.Scope(
   "MG",-45.22,-20.1,-43.92,-19.49)));
  assertFalse(grid.hasEcho(new InfraredPlan.Scope(
   "MG",-45.22,-20.1,-43.92,-19.49)));
 }
 @Test public void unknownCellsAreNotEcho(){
  InfraredPlan.Scope scope=new InfraredPlan.Scope(
   "SP",-47,-24,-46,-23);
  RadarGrid unknown=RadarGrid.sampledGrid(new double[]{-24,-23},
   new double[]{-47,-46},
   new float[]{Float.NaN,Float.NaN,Float.NaN,Float.NaN});
  assertFalse(unknown.hasLocalReturns(scope));
  assertFalse(unknown.hasEcho(scope));
  // Abaixo da escala (<5 dBZ) tambem nao e eco.
  RadarGrid weak=RadarGrid.sampledGrid(new double[]{-24,-23},
   new double[]{-47,-46},new float[]{0f,2f,4f,4.9f});
  assertTrue(weak.hasLocalReturns(scope));
  assertFalse(weak.hasEcho(scope));
 }
 @Test public void sampleOutsideGridIsUnavailable(){
  RadarGrid grid=RadarGrid.sampledGrid(new double[]{-24,-23},
   new double[]{-47,-46},new float[]{10f,20f,30f,40f});
  assertEquals(40f,grid.sample(-23,-46),0.001f);
  assertTrue(Float.isNaN(grid.sample(90,180)));
  assertTrue(Float.isNaN(grid.sample(-10,-46)));
  assertTrue(Float.isNaN(grid.sample(Double.NaN,-46)));
 }
 @Test public void invalidGridIsRefused(){
  try{
   RadarGrid.sampledGrid(new double[]{-24},new double[]{-47,-46},
    new float[]{1f,2f});
   fail("Grade de uma linha nao e grade");
  }catch(IllegalArgumentException expected){}
  try{
   RadarGrid.sampledGrid(new double[]{-24,-23},
    new double[]{-47,-46},new float[]{1f,2f,3f});
   fail("Celulas faltando nao viram grade");
  }catch(IllegalArgumentException expected){}
 }
}
