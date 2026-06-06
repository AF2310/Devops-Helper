using System.IO;

namespace Assignment6;

// Saves reports to JSON files.
public static class ReportWriter
{
    // Writes one report file into the given folder.
    public static string Save(ResultReport report, string directory)
    {
        try
        {
            if (!Directory.Exists(directory))
            {
                Directory.CreateDirectory(directory);
            }

            string fileName = Path.Combine(directory, $"devops_report_{DateTime.UtcNow:yyyyMMddHHmmss}.json");
            File.WriteAllText(fileName, report.ToJson());

            return fileName;
        }
        catch
        {
            return string.Empty;
        }
    }
}
