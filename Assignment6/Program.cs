namespace Assignment6;

// Program start point for the Windows Forms app.
internal static class Program
{
    [STAThread]
    // Entry point for the whole application.
    private static void Main()
    {
        ApplicationConfiguration.Initialize();

        // Start the main window.
        Application.Run(new MainForm());
    }
}