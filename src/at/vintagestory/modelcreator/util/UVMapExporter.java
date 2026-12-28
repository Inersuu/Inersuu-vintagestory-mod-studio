package at.vintagestory.modelcreator.util;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;
import javax.imageio.ImageIO;
import org.newdawn.slick.Color;
import at.vintagestory.modelcreator.ModelCreator;
import at.vintagestory.modelcreator.model.Element;
import at.vintagestory.modelcreator.model.Face;

public class UVMapExporter
{
	public void Export(String path) {
		Set<String> textureCodes = new LinkedHashSet<>();
		collectTextureCodes(ModelCreator.currentProject.rootElements, textureCodes);

		if (textureCodes.size() <= 1) {
			exportFiltered(path, null);
			return;
		}

		// Multi-texture models: export combined + per-texture UV sheets so textures do not overwrite each other
		exportFiltered(path, null);
		String base = path.endsWith(".png") ? path.substring(0, path.length() - 4) : path;
		for (String code : textureCodes) {
			String safe = code.replaceAll("[^a-zA-Z0-9._-]", "_");
			exportFiltered(base + "_" + safe + ".png", code);
		}
	}

	private void collectTextureCodes(ArrayList<Element> elements, Set<String> codes) {
		for (Element elem : elements) {
			for (Face face : elem.getAllFaces()) {
				if (!face.isEnabled()) continue;
				String code = face.getTextureCode();
				if (code != null && !code.isEmpty() && !"null".equals(code)) {
					codes.add(code);
				}
			}
			collectTextureCodes(elem.ChildElements, codes);
		}
	}

	private void exportFiltered(String path, String onlyTextureCode) {
		int width = Math.max(1, (int)(ModelCreator.currentProject.TextureWidth * ModelCreator.noTexScale));
		int height = Math.max(1, (int)(ModelCreator.currentProject.TextureHeight * ModelCreator.noTexScale));
		BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

		drawElementList(img, ModelCreator.currentProject.rootElements, onlyTextureCode);

		try {
			ImageIO.write(img, "PNG", new File(path));
		} catch (IOException e) {
			e.printStackTrace();
		}
	}

	private void drawElementList(BufferedImage img, ArrayList<Element> elements, String onlyTextureCode)
	{
		for (Element elem : elements) {
			Face[] faces = elem.getAllFaces();
			for (int i = 0; i < faces.length; i++) {
				if (!faces[i].isEnabled()) continue;
				if (onlyTextureCode != null && !onlyTextureCode.equals(faces[i].getTextureCode())) continue;

				drawElementFace(img, faces[i], elem);
			}

			drawElementList(img, elem.ChildElements, onlyTextureCode);
		}
	}

	private void drawElementFace(BufferedImage img, Face face, Element elem)
	{
		int imgW = img.getWidth();
		int imgH = img.getHeight();
		double startX = clamped((face.getStartU() * ModelCreator.noTexScale), 0, imgW);
		double startY = clamped((face.getStartV() * ModelCreator.noTexScale), 0, imgH);
		double endX = clamped((face.getEndU() * ModelCreator.noTexScale), 0, imgW);
		double endY = clamped((face.getEndV() * ModelCreator.noTexScale), 0, imgH);

		Color color = face.getFaceColor();
		int r = Math.min(255, Math.max(0, (int)(255 * color.r * elem.brightnessByFace[face.getSide()])));
		int g = Math.min(255, Math.max(0, (int)(255 * color.g * elem.brightnessByFace[face.getSide()])));
		int b = Math.min(255, Math.max(0, (int)(255 * color.b * elem.brightnessByFace[face.getSide()])));

		int rgba = (76 << 24) | (r << 16) | (g << 8) | b;

		int minX = Math.max(0, (int)Math.min(startX, endX));
		int minY = Math.max(0, (int)Math.min(startY, endY));

		double mx = Math.round(Math.max(startX, endX) * 1000.0) / 1000.0;
		double my = Math.round(Math.max(startY, endY) * 1000.0) / 1000.0;

		int maxX = Math.min(imgW, (int)Math.ceil(mx));
		int maxY = Math.min(imgH, (int)Math.ceil(my));

		for (int x = minX; x < maxX; x++) {
			for (int y = minY; y < maxY; y++) {
				img.setRGB(x, y, rgba);
			}
		}
	}

	double clamped(double val, double min, double max) {
		return Math.max(min, Math.min(val, max));
	}

}
