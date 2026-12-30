namespace YuhanMod
{
    /// <summary>나중에 더한 기능들의 설정 (Mods/YuhanMod/Extras.ini)</summary>
    internal static class Extras
    {
        public static float RawEat = 1f, NewCrops = 1f, SeedBox = 3f, Toilet = 1f, ToiletFertilizer = 1f,
            Monsters = 1f, MonsterDamage = 1f, MonsterRespawn = 3f, ShopManners = 1f, Accident = 3f, Lines = 1f;

        public static void Load()
        {
            Ini ini = new Ini("Extras.ini");
            ini.Read("RawEat", ref RawEat);
            ini.Read("NewCrops", ref NewCrops);
            ini.Read("SeedBox", ref SeedBox, 8f);
            ini.Read("Toilet", ref Toilet);
            ini.Read("ToiletFertilizer", ref ToiletFertilizer, 10f);
            ini.Read("Monsters", ref Monsters, 3f);
            ini.Read("MonsterDamage", ref MonsterDamage, 10f);
            ini.Read("MonsterRespawn", ref MonsterRespawn, 60f);
            ini.Read("ShopManners", ref ShopManners, 3f);
            ini.Read("Accident", ref Accident, 30f);
            ini.Read("Lines", ref Lines, 5f);
        }
    }
}
