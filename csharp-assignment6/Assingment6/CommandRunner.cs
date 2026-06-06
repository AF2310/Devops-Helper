using System.Diagnostics;
using System.Threading;
using System.Threading.Tasks;

namespace Assignment6;

// Stores the result from one command run.
public class CommandResult
{
    public CommandResult(int exitCode, string standardOutput, string standardError, TimeSpan duration)
    {
        ExitCode = exitCode;
        StdOut = standardOutput;
        StdErr = standardError;
        Duration = duration;
    }

    public int ExitCode { get; }
    public string StdOut { get; }
    public string StdErr { get; }
    public TimeSpan Duration { get; }
}

// Runs command line programs like dotnet restore, build, and test.
public static class CommandRunner
{
    // Runs one command and waits for it to finish.
    public static CommandResult Run(string fileName, string arguments, string workingDirectory)
    {
        ProcessStartInfo processInfo = new ProcessStartInfo
        {
            FileName = fileName,
            Arguments = arguments,
            WorkingDirectory = workingDirectory,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            UseShellExecute = false,
            CreateNoWindow = true
        };

        Stopwatch stopwatch = Stopwatch.StartNew();
        using Process process = Process.Start(processInfo)!;

        string stdout = process.StandardOutput.ReadToEnd();
        string stderr = process.StandardError.ReadToEnd();
        process.WaitForExit();
        stopwatch.Stop();

        return new CommandResult(process.ExitCode, stdout ?? string.Empty, stderr ?? string.Empty, stopwatch.Elapsed);
    }

    // Runs one command in the background and supports cancellation.
    public static async Task<CommandResult> RunAsync(string fileName, string arguments, string workingDirectory, CancellationToken ct)
    {
        ProcessStartInfo processInfo = new ProcessStartInfo
        {
            FileName = fileName,
            Arguments = arguments,
            WorkingDirectory = workingDirectory,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            UseShellExecute = false,
            CreateNoWindow = true
        };

        Stopwatch stopwatch = Stopwatch.StartNew();
        using Process process = new Process();
        process.StartInfo = processInfo;

        try
        {
            process.Start();

            Task<string> outputTask = process.StandardOutput.ReadToEndAsync();
            Task<string> errorTask = process.StandardError.ReadToEndAsync();
            await process.WaitForExitAsync(ct);

            if (ct.IsCancellationRequested && !process.HasExited)
            {
                try
                {
                    process.Kill(true);
                }
                catch
                {
                }
            }

            string stdout = string.Empty;
            string stderr = string.Empty;

            try
            {
                stdout = await outputTask;
            }
            catch
            {
                stdout = string.Empty;
            }

            try
            {
                stderr = await errorTask;
            }
            catch
            {
                stderr = string.Empty;
            }

            stopwatch.Stop();
            int exitCode = process.HasExited ? process.ExitCode : -1;
            return new CommandResult(exitCode, stdout, stderr, stopwatch.Elapsed);
        }
        catch (OperationCanceledException)
        {
            try
            {
                if (!process.HasExited)
                {
                    process.Kill(true);
                }
            }
            catch
            {
            }

            stopwatch.Stop();
            return new CommandResult(-1, string.Empty, "Cancelled", stopwatch.Elapsed);
        }
        catch (Exception ex)
        {
            stopwatch.Stop();
            return new CommandResult(-1, string.Empty, ex.Message, stopwatch.Elapsed);
        }
    }
}
