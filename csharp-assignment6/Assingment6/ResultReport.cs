using System.Text.Json;

namespace Assignment6;

// One step in the run, such as restore, build, or test.
public class StepResult
{
    public string Name { get; set; }
    public bool Success { get; set; }
    public int ExitCode { get; set; }
    public string Output { get; set; }
    public string Error { get; set; }
    public TimeSpan Duration { get; set; }

    public StepResult()
    {
        Name = string.Empty;
        Output = string.Empty;
        Error = string.Empty;
    }
}

// Holds all the results for one project or solution.
public class ResultReport
{
    public string TargetPath { get; set; }
    public List<StepResult> Steps { get; }

    public ResultReport()
    {
        TargetPath = string.Empty;
        Steps = new List<StepResult>();
    }

    // Converts the report to readable JSON text.
    public string ToJson()
    {
        JsonSerializerOptions options = new JsonSerializerOptions();
        options.WriteIndented = true;

        return JsonSerializer.Serialize(this, options);
    }
}
