using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace PocketDesk.Host;

internal sealed class TrustSettings
{
    public string HostId { get; set; } = Guid.NewGuid().ToString("N");
    public bool AllowRememberedDevices { get; set; }
    public List<RememberedDevice> Devices { get; set; } = [];
}

internal sealed class RememberedDevice
{
    public string Id { get; set; } = "";
    public string Name { get; set; } = "";
    public string Transport { get; set; } = "";
    public string TokenHash { get; set; } = "";
}

internal static class TrustSettingsStore
{
    private static readonly string SettingsPath = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
        "PocketDesk",
        "trusted-devices.json");

    public static TrustSettings Load()
    {
        try
        {
            if (File.Exists(SettingsPath))
            {
                var settings = JsonSerializer.Deserialize<TrustSettings>(File.ReadAllText(SettingsPath));
                if (settings is not null && Guid.TryParse(settings.HostId, out _))
                {
                    settings.Devices ??= [];
                    return settings;
                }
            }
        }
        catch { }
        return new TrustSettings();
    }

    public static void Save(TrustSettings settings)
    {
        var directory = Path.GetDirectoryName(SettingsPath)!;
        Directory.CreateDirectory(directory);
        var temporaryPath = SettingsPath + ".tmp";
        File.WriteAllText(temporaryPath, JsonSerializer.Serialize(settings));
        File.Move(temporaryPath, SettingsPath, overwrite: true);
    }

    public static string HashToken(string token) => Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(token)));

    public static bool TokenMatches(string supplied, string savedHash)
    {
        try
        {
            var expected = Convert.FromHexString(savedHash);
            var actual = SHA256.HashData(Encoding.UTF8.GetBytes(supplied));
            return CryptographicOperations.FixedTimeEquals(actual, expected);
        }
        catch (FormatException) { return false; }
    }
}
