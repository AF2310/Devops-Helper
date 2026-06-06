using System.IO;
using System.Text.Json;

namespace Assignment6;

// Stores a small amount of user settings on disk.
public class AppSettings
{
    private const string FileName = "devops_settings.json";

    public string LastFolder { get; set; }

    public AppSettings()
    {
        LastFolder = string.Empty;
    }

    // Loads settings from the JSON file if it exists.
    public static AppSettings Load()
    {
        try
        {
            if (!File.Exists(FileName))
            {
                return new AppSettings();
            }

            string json = File.ReadAllText(FileName);
            AppSettings? settings = JsonSerializer.Deserialize<AppSettings>(json);

            if (settings == null)
            {
                return new AppSettings();
            }

            return settings;
        }
        catch
        {
            return new AppSettings();
        }
    }

    // Saves the current settings to disk.
    public void Save()
    {
        try
        {
            JsonSerializerOptions options = new JsonSerializerOptions();
            options.WriteIndented = true;

            string json = JsonSerializer.Serialize(this, options);
            File.WriteAllText(FileName, json);
        }
        catch
        {
            // If saving fails, the app still keeps working.
        }
    }
}
