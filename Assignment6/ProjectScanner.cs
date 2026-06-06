using System.IO;

namespace Assignment6;

// Looks for solution and project files inside a folder.
public static class ProjectScanner
{
    // Returns all .sln and .csproj files found under the given folder.
    public static string[] FindSolutionsAndProjects(string folder)
    {
        if (string.IsNullOrWhiteSpace(folder) || !Directory.Exists(folder))
        {
            return Array.Empty<string>();
        }

        List<string> results = new List<string>();

        try
        {
            string[] solutionFiles = Directory.GetFiles(folder, "*.sln", SearchOption.AllDirectories);
            string[] projectFiles = Directory.GetFiles(folder, "*.csproj", SearchOption.AllDirectories);

            results.AddRange(solutionFiles);
            results.AddRange(projectFiles);
        }
        catch
        {
            // If something goes wrong, we return the files that were found so far.
        }

        return results.ToArray();
    }
}
