namespace PocketDesk.Host;

internal static class Program
{
    [STAThread]
    private static void Main(string[] args)
    {
        ApplicationConfiguration.Initialize();
        var startInBackground = args.Any(argument =>
            argument.Equals("--background", StringComparison.OrdinalIgnoreCase));
        Application.Run(new MainForm(startInBackground));
    }
}
