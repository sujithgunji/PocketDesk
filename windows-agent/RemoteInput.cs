using System.Runtime.InteropServices;

namespace PocketDesk.Host;

internal static class RemoteInput
{
    private const uint MouseLeftDown = 0x0002;
    private const uint MouseLeftUp = 0x0004;
    private const uint MouseRightDown = 0x0008;
    private const uint MouseRightUp = 0x0010;
    private const uint MouseWheel = 0x0800;
    private const uint KeyUp = 0x0002;
    private const uint KeyUnicode = 0x0004;
    private static readonly Size ScreenSize = SystemInformation.PrimaryMonitorSize;
    private static bool _leftButtonDown;

    public static void Move(double normalizedX, double normalizedY)
    {
        var x = Math.Clamp(normalizedX, 0, 1);
        var y = Math.Clamp(normalizedY, 0, 1);
        Cursor.Position = new Point((int)(x * (ScreenSize.Width - 1)), (int)(y * (ScreenSize.Height - 1)));
    }

    public static void Click(double normalizedX, double normalizedY)
    {
        Move(normalizedX, normalizedY);
        MouseDown();
        MouseUp();
    }

    public static void MouseDown()
    {
        mouse_event(MouseLeftDown, 0, 0, 0, UIntPtr.Zero);
        _leftButtonDown = true;
    }

    public static void MouseUp()
    {
        mouse_event(MouseLeftUp, 0, 0, 0, UIntPtr.Zero);
        _leftButtonDown = false;
    }

    public static void RightClick(double normalizedX, double normalizedY)
    {
        Move(normalizedX, normalizedY);
        mouse_event(MouseRightDown, 0, 0, 0, UIntPtr.Zero);
        mouse_event(MouseRightUp, 0, 0, 0, UIntPtr.Zero);
    }

    public static void Scroll(int delta)
    {
        mouse_event(MouseWheel, 0, 0, unchecked((uint)delta), UIntPtr.Zero);
    }

    public static void ReleaseMouseButtons()
    {
        if (_leftButtonDown) MouseUp();
    }

    public static void TypeText(string text)
    {
        foreach (var character in text)
        {
            SendUnicode(character, false);
            SendUnicode(character, true);
        }
    }

    public static void PressKey(string name)
    {
        var key = name.ToUpperInvariant() switch
        {
            "ENTER" => Keys.Enter,
            "ESCAPE" => Keys.Escape,
            "TAB" => Keys.Tab,
            "BACKSPACE" => Keys.Back,
            "SPACE" => Keys.Space,
            "ARROWUP" => Keys.Up,
            "ARROWDOWN" => Keys.Down,
            "ARROWLEFT" => Keys.Left,
            "ARROWRIGHT" => Keys.Right,
            "CTRL+A" => Keys.A,
            "CTRL+C" => Keys.C,
            "CTRL+V" => Keys.V,
            "CTRL+Z" => Keys.Z,
            _ => Keys.None,
        };
        if (key == Keys.None) return;
        var control = name.StartsWith("CTRL+", StringComparison.OrdinalIgnoreCase);
        if (control) KeybdEvent((byte)Keys.ControlKey, 0, 0, UIntPtr.Zero);
        KeybdEvent((byte)key, 0, 0, UIntPtr.Zero);
        KeybdEvent((byte)key, 0, KeyUp, UIntPtr.Zero);
        if (control) KeybdEvent((byte)Keys.ControlKey, 0, KeyUp, UIntPtr.Zero);
    }

    public static IntPtr GetForegroundWindow() => GetForegroundWindowNative();

    public static void RestoreForegroundWindow(IntPtr handle)
    {
        if (handle != IntPtr.Zero) SetForegroundWindow(handle);
    }

    private static void SendUnicode(char character, bool keyUp)
    {
        var input = new Input
        {
            Type = 1,
            Union = new InputUnion
            {
                Keyboard = new KeyboardInput
                {
                    VirtualKey = 0,
                    ScanCode = character,
                    Flags = KeyUnicode | (keyUp ? KeyUp : 0),
                    Time = 0,
                    ExtraInfo = UIntPtr.Zero,
                }
            }
        };
        SendInput(1, new[] { input }, Marshal.SizeOf<Input>());
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct Input
    {
        public uint Type;
        public InputUnion Union;
    }

    [StructLayout(LayoutKind.Explicit)]
    private struct InputUnion
    {
        [FieldOffset(0)] public KeyboardInput Keyboard;
        [FieldOffset(0)] public MouseInput Mouse;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct KeyboardInput
    {
        public ushort VirtualKey;
        public ushort ScanCode;
        public uint Flags;
        public uint Time;
        public UIntPtr ExtraInfo;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct MouseInput
    {
        public int X;
        public int Y;
        public uint MouseData;
        public uint Flags;
        public uint Time;
        public UIntPtr ExtraInfo;
    }

    [DllImport("user32.dll", SetLastError = true)]
    private static extern uint SendInput(uint count, Input[] inputs, int size);

    [DllImport("user32.dll")]
    private static extern void mouse_event(uint flags, int dx, int dy, uint data, UIntPtr extraInfo);

    [DllImport("user32.dll", EntryPoint = "GetForegroundWindow")]
    private static extern IntPtr GetForegroundWindowNative();

    [DllImport("user32.dll")]
    private static extern bool SetForegroundWindow(IntPtr handle);

    [DllImport("user32.dll", EntryPoint = "keybd_event")]
    private static extern void KeybdEvent(byte key, byte scan, uint flags, UIntPtr extraInfo);
}
