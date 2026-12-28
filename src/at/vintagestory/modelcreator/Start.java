package at.vintagestory.modelcreator;

import java.awt.Color;
import java.io.File;
import javax.swing.BorderFactory;
import javax.swing.JOptionPane;
import javax.swing.UIManager;
import org.lwjgl.LWJGLUtil;
import at.vintagestory.modelcreator.modstudio.gui.VsTheme;

public class Start
{
	public static Color BorderColor = VsTheme.BORDER;
	public static javax.swing.border.Border Border = BorderFactory.createLineBorder(BorderColor, 0);

	private static File resolveNativesDir(String platformSubdir)
	{
		File cwdNatives = new File("./natives/" + platformSubdir + "/");
		if (cwdNatives.isDirectory()) {
			return cwdNatives;
		}
		try {
			File codeSource = new File(Start.class.getProtectionDomain().getCodeSource().getLocation().toURI());
			File baseDir = codeSource.isFile() ? codeSource.getParentFile() : codeSource;
			File[] candidates = new File[] {
				new File(baseDir, "natives/" + platformSubdir),
				new File(baseDir, "../natives/" + platformSubdir),
				new File(baseDir, "../../natives/" + platformSubdir)
			};
			for (File candidate : candidates) {
				if (candidate.isDirectory()) {
					return candidate;
				}
			}
		} catch (Exception ignored) {
		}
		return cwdNatives;
	}

	public static void main(String[] args)
	{
		int featureVersion = Runtime.version().feature();
		if (featureVersion < 17)
		{
			JOptionPane.showMessageDialog(null, "You need Java 17+ (recommended Java 23) to run this program.");
			return;
		}

		System.setProperty("org.lwjgl.util.Debug", "true");

		File jglLib = null;
		switch(LWJGLUtil.getPlatform())
		{
		    case LWJGLUtil.PLATFORM_WINDOWS:
		    {
		        jglLib = resolveNativesDir("windows");
		    }
		    break;

		    case LWJGLUtil.PLATFORM_LINUX:
		    {
		        jglLib = resolveNativesDir("linux");
		    }
		    break;

		    case LWJGLUtil.PLATFORM_MACOSX:
		    {
		        jglLib = resolveNativesDir("macosx");
		    }
		    break;
		}

		if (jglLib != null) {
			System.setProperty("org.lwjgl.librarypath", jglLib.getAbsolutePath());
		}

		try
		{
			VsTheme.install();
		}
		catch (Exception e)
		{
			e.printStackTrace();
			JOptionPane.showMessageDialog(null, e);
		}

		try {
			new ModelCreator("(untitled) - " + ModelCreator.windowTitle, args);
		} catch(Exception e1) {
			e1.printStackTrace();
			JOptionPane.showMessageDialog(
				null,
				"Program crashed, please make a screenshot of this message and report it, program will exit now sorry about that :(\nException: " + e1 + "\n" + ModelCreator.stackTraceToString(e1),
				"Crash!",
				JOptionPane.ERROR_MESSAGE,
				null
			);
		}

	}
}
