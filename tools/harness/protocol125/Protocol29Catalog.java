import java.util.ArrayList;
import java.util.List;

/** Registry of all Protocol 29 scenarios (the 13 original + comprehensive mod-surface expansion). */
final class Protocol29Catalog {
  private Protocol29Catalog() {
  }

  static List<Protocol29Scenario.Spec> forVariant(String variant) {
    if ("vanilla".equals(variant)) {
      return all();
    }
    if ("forge-1.2.5".equals(variant)) {
      List<Protocol29Scenario.Spec> forge = new ArrayList<Protocol29Scenario.Spec>();
      forge.addAll(ScenariosForgeLoginChannels.all());
      forge.addAll(ScenariosForgeWorld.all());
      return forge;
    }
    throw new IllegalArgumentException("unknown --variant: " + variant);
  }

  static List<Protocol29Scenario.Spec> all() {
    List<Protocol29Scenario.Spec> all = new ArrayList<Protocol29Scenario.Spec>();
    all.addAll(ScenariosLogin.all());
    all.addAll(ScenariosCustomPayload.all());
    all.addAll(ScenariosEntities.all());
    all.addAll(ScenariosWindows.all());
    all.addAll(ScenariosTileEntities.all());
    all.addAll(ScenariosCustomPayloadExtra.all());
    all.addAll(ScenariosTileEntitiesExtra.all());
    all.addAll(ScenariosWindowsExtra.all());
    all.addAll(ScenariosBrewingEnchant.all());
    all.addAll(ScenariosItemsNbtMap.all());
    all.addAll(ScenariosMobsPassive.all());
    all.addAll(ScenariosMobsHostile.all());
    all.addAll(ScenariosVehicles.all());
    all.addAll(ScenariosMotion.all());
    all.addAll(ScenariosBlockEvents.all());
    all.addAll(ScenariosExplosionsWeather.all());
    all.addAll(ScenariosAbilitiesCreative.all());
    all.addAll(ScenariosKicksAccess.all());
    all.addAll(ScenariosKicksGameplay.all());
    return all;
  }
}
