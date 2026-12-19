using System.Drawing.Imaging;
using System.Runtime.InteropServices;

namespace PocketDesk.Host;

internal static class ScreenCapture
{
    public static string CaptureJpegBase64()
    {
        var screen = Screen.PrimaryScreen ?? throw new InvalidOperationException("No primary display is available.");
        var bounds = screen.Bounds;
        var scale = Math.Min(1.0, 1024.0 / bounds.Width);
        var width = Math.Max(1, (int)(bounds.Width * scale));
        var height = Math.Max(1, (int)(bounds.Height * scale));
        using var source = new Bitmap(bounds.Width, bounds.Height);
        using (var graphics = Graphics.FromImage(source))
            graphics.CopyFromScreen(bounds.Location, Point.Empty, bounds.Size, CopyPixelOperation.SourceCopy);

        using var preview = new Bitmap(width, height);
        using (var graphics = Graphics.FromImage(preview))
        {
            graphics.InterpolationMode = System.Drawing.Drawing2D.InterpolationMode.HighQualityBicubic;
            graphics.DrawImage(source, new Rectangle(0, 0, width, height));
        }

        var encoder = ImageCodecInfo.GetImageEncoders().First(codec => codec.MimeType == "image/jpeg");
        using var parameters = new EncoderParameters(1);
        parameters.Param[0] = new EncoderParameter(System.Drawing.Imaging.Encoder.Quality, 43L);
        using var stream = new MemoryStream();
        preview.Save(stream, encoder, parameters);
        return Convert.ToBase64String(stream.ToArray());
    }
}
