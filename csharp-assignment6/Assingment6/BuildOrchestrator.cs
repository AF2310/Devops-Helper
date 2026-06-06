namespace Assignment6;

// Runs the standard restore, build, and test steps for one target.
public class BuildOrchestrator
{
    private readonly string workingDirectory;

    // The working directory is the folder that contains the target project or solution.
    public BuildOrchestrator(string workingDirectory)
    {
        this.workingDirectory = workingDirectory;
    }

    // Runs the three standard dotnet commands one after the other.
    public async Task<ResultReport> RunAsync(string targetPath, CancellationToken ct)
    {
        ResultReport report = new ResultReport();
        report.TargetPath = targetPath;

        // Step 1: restore packages.
        CommandResult restoreResult = await CommandRunner.RunAsync(
            "dotnet",
            "restore \"" + targetPath + "\"",
            workingDirectory,
            ct);

        StepResult restoreStep = CreateStepResult("restore", restoreResult);
        report.Steps.Add(restoreStep);

        if (ct.IsCancellationRequested)
        {
            return report;
        }

        // Step 2: build the project or solution.
        CommandResult buildResult = await CommandRunner.RunAsync(
            "dotnet",
            "build \"" + targetPath + "\" --nologo",
            workingDirectory,
            ct);

        StepResult buildStep = CreateStepResult("build", buildResult);
        report.Steps.Add(buildStep);

        if (ct.IsCancellationRequested)
        {
            return report;
        }

        // Step 3: run tests.
        CommandResult testResult = await CommandRunner.RunAsync(
            "dotnet",
            "test \"" + targetPath + "\" --nologo --verbosity minimal",
            workingDirectory,
            ct);

        StepResult testStep = CreateStepResult("test", testResult);
        report.Steps.Add(testStep);

        return report;
    }

    // Creates one step entry from a command result.
    private static StepResult CreateStepResult(string stepName, CommandResult commandResult)
    {
        StepResult stepResult = new StepResult();
        stepResult.Name = stepName;
        stepResult.Success = commandResult.ExitCode == 0;
        stepResult.ExitCode = commandResult.ExitCode;
        stepResult.Output = commandResult.StdOut;
        stepResult.Error = commandResult.StdErr;
        stepResult.Duration = commandResult.Duration;

        return stepResult;
    }
}
