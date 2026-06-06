using System.IO;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;

namespace Assignment6;

// Main window for the Development Operations Helper.
public class MainForm : Form
{
    // Input controls.
    private readonly TextBox folderTextBox;
    private readonly Button browseButton;
    private readonly Button runButton;
    private readonly Button cancelButton;

    // Progress and output controls.
    private readonly ProgressBar runProgressBar;
    private readonly TextBox outputTextBox;

    // Saved settings and cancellation token.
    // Initialize to a default instance so the non-nullable field is always assigned.
    private AppSettings appSettings = new AppSettings();
    private CancellationTokenSource? cancellationSource;

    public MainForm()
    {
        Text = "Development Operations Helper";
        Width = 900;
        Height = 700;
        StartPosition = FormStartPosition.CenterScreen;

        folderTextBox = new TextBox();
        browseButton = new Button();
        runButton = new Button();
        cancelButton = new Button();
        runProgressBar = new ProgressBar();
        outputTextBox = new TextBox();

        CreateLayout();
        LoadSettings();
        WireEvents();
    }

    // Builds the controls on the form.
    private void CreateLayout()
    {
        folderTextBox.Dock = DockStyle.Top;

        browseButton.Text = "Browse...";
        browseButton.AutoSize = true;

        runButton.Text = "Run Checks";
        runButton.AutoSize = true;

        cancelButton.Text = "Cancel";
        cancelButton.AutoSize = true;
        cancelButton.Visible = false;

        runProgressBar.Dock = DockStyle.Top;
        runProgressBar.Visible = false;

        outputTextBox.Multiline = true;
        outputTextBox.ScrollBars = ScrollBars.Both;
        outputTextBox.Dock = DockStyle.Fill;
        outputTextBox.ReadOnly = true;

        FlowLayoutPanel topPanel = new FlowLayoutPanel();
        topPanel.Dock = DockStyle.Top;
        topPanel.AutoSize = true;
        topPanel.Controls.Add(folderTextBox);
        topPanel.Controls.Add(browseButton);
        topPanel.Controls.Add(runButton);
        topPanel.Controls.Add(cancelButton);

        Controls.Add(outputTextBox);
        Controls.Add(runProgressBar);
        Controls.Add(topPanel);
    }

    // Loads the last used folder from the settings file.
    private void LoadSettings()
    {
        appSettings = AppSettings.Load();

        if (!string.IsNullOrWhiteSpace(appSettings.LastFolder))
        {
            folderTextBox.Text = appSettings.LastFolder;
        }
    }

    // Connects buttons to their actions.
    private void WireEvents()
    {
        browseButton.Click += (_, _) => BrowseFolder();
        runButton.Click += async (_, _) => await RunChecksAsync();
        cancelButton.Click += (_, _) => CancelRun();
    }

    // Lets the user pick a folder from the file system.
    private void BrowseFolder()
    {
        using FolderBrowserDialog dialog = new FolderBrowserDialog();

        DialogResult result = dialog.ShowDialog();
        if (result == DialogResult.OK)
        {
            folderTextBox.Text = dialog.SelectedPath;
            appSettings.LastFolder = dialog.SelectedPath;
            appSettings.Save();
        }
    }

    // Adds one line of text to the output box.
    private void AppendLine(string text)
    {
        if (InvokeRequired)
        {
            Invoke(new Action<string>(AppendLine), text);
            return;
        }

        outputTextBox.AppendText(text + Environment.NewLine);
        outputTextBox.SelectionStart = outputTextBox.Text.Length;
        outputTextBox.ScrollToCaret();
    }

    // Runs checks for every discovered project or solution file.
    private async Task RunChecksAsync()
    {
        outputTextBox.Clear();

        string folder = folderTextBox.Text.Trim();
        if (string.IsNullOrWhiteSpace(folder) || !Directory.Exists(folder))
        {
            MessageBox.Show("Please select a valid folder.", "Input error", MessageBoxButtons.OK, MessageBoxIcon.Warning);
            return;
        }

        string[] targets = ProjectScanner.FindSolutionsAndProjects(folder);
        if (targets.Length == 0)
        {
            AppendLine("No .sln or .csproj files were found.");
            return;
        }

        SetRunningState(true, targets.Length);
        cancellationSource = new CancellationTokenSource();

        AppendLine("Starting checks...");

        try
        {
            for (int index = 0; index < targets.Length; index++)
            {
                if (cancellationSource.IsCancellationRequested)
                {
                    AppendLine("Run cancelled by the user.");
                    break;
                }

                string targetPath = targets[index];
                AppendLine(string.Empty);
                AppendLine("Target " + (index + 1) + " of " + targets.Length + ": " + targetPath);

                BuildOrchestrator orchestrator = new BuildOrchestrator(folder);
                ResultReport report = await orchestrator.RunAsync(targetPath, cancellationSource.Token);

                WriteReportToScreen(report);

                string reportFolder = Path.Combine(folder, "devops_reports");
                string savedFile = ReportWriter.Save(report, reportFolder);

                if (string.IsNullOrWhiteSpace(savedFile))
                {
                    AppendLine("Report could not be saved.");
                }
                else
                {
                    AppendLine("Report saved to: " + savedFile);
                }

                runProgressBar.Value = index + 1;
            }

            appSettings.LastFolder = folder;
            appSettings.Save();
        }
        finally
        {
            cancellationSource.Dispose();
            cancellationSource = null;
            SetRunningState(false, targets.Length);
        }
    }

    // Shows the steps from one report in the output box.
    private void WriteReportToScreen(ResultReport report)
    {
        AppendLine("Running: " + report.TargetPath);

        foreach (StepResult step in report.Steps)
        {
            AppendLine("Step: " + step.Name);
            AppendLine("  Success: " + step.Success);
            AppendLine("  Exit code: " + step.ExitCode);
            AppendLine("  Time: " + step.Duration);

            if (!string.IsNullOrWhiteSpace(step.Output))
            {
                AppendLine("  Output:");
                AppendLine(step.Output);
            }

            if (!string.IsNullOrWhiteSpace(step.Error))
            {
                AppendLine("  Error:");
                AppendLine(step.Error);
            }
        }
    }

    // Updates the buttons and progress bar while the app is running checks.
    private void SetRunningState(bool isRunning, int totalTargets)
    {
        runButton.Enabled = !isRunning;
        cancelButton.Visible = isRunning;

        runProgressBar.Visible = isRunning;
        runProgressBar.Minimum = 0;
        runProgressBar.Maximum = totalTargets;
        runProgressBar.Value = 0;
    }

    // Requests cancellation for the current run.
    private void CancelRun()
    {
        if (cancellationSource == null)
        {
            return;
        }

        if (!cancellationSource.IsCancellationRequested)
        {
            cancellationSource.Cancel();
            AppendLine("Cancellation requested.");
        }
    }
}
