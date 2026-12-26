package wsa.llwvm.util.render;

import java.awt.Color;

public final class ColorUtil {
   public static Color setAlpha(Color color, float alpha) {
      return new Color(color.getRed(), color.getGreen(), color.getBlue(), Math.max(Math.min((int)alpha, 255), 0));
   }

   public static int setAlpha(int hex, int alpha) {
      return hex & 16777215 | alpha << 24;
   }

   public static Color getHealthColor(float health, float maxHealth) {
      float[] fractions = new float[]{0.0F, 0.5F, 1.0F};
      Color[] colors = new Color[]{new Color(108, 0, 0), new Color(255, 51, 0), Color.GREEN};
      float progress = health / maxHealth;
      Color c = null;

      try {
         c = blendColors(fractions, colors, progress);
      } catch (Exception var7) {
      }

      return c != null ? c.brighter() : Color.WHITE;
   }

   public static Color blendColors(float[] fractions, Color[] colors, float progress) {
      if (fractions.length == colors.length) {
         int[] indices = getFractionIndices(fractions, progress);
         float[] range = new float[]{fractions[indices[0]], fractions[indices[1]]};
         Color[] colorRange = new Color[]{colors[indices[0]], colors[indices[1]]};
         float max = range[1] - range[0];
         float value = progress - range[0];
         float weight = value / max;
         return blend(colorRange[0], colorRange[1], 1.0F - weight);
      } else {
         return null;
      }
   }

   public static Color fade(Color color, int index, int count) {
      float[] hsb = new float[3];
      Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), hsb);
      float brightness = Math.abs(((float)(System.currentTimeMillis() % 2000L) / 1000.0F + (float)index / (count + 1) * 2.0F) % 2.0F - 1.0F);
      brightness = 0.5F + 0.5F * brightness;
      hsb[2] = brightness % 2.0F;
      return Color.getHSBColor(hsb[0], hsb[1], hsb[2]);
   }

   public static int getRainbow(int speed, int offset) {
      float hue = (float)((System.currentTimeMillis() + offset) % speed);
      hue /= speed;
      return Color.getHSBColor(hue, 0.75F, 1.0F).getRGB();
   }

   public static int[] getFractionIndices(float[] fractions, float progress) {
      int[] range = new int[2];
      int startPoint = 0;

      while (startPoint < fractions.length && fractions[startPoint] <= progress) {
         startPoint++;
      }

      if (startPoint >= fractions.length) {
         startPoint = fractions.length - 1;
      }

      range[0] = startPoint - 1;
      range[1] = startPoint;
      return range;
   }

   public static Color blend(Color color1, Color color2, double ratio) {
      float r = (float)ratio;
      float ir = 1.0F - r;
      float[] rgb1 = color1.getColorComponents(new float[3]);
      float[] rgb2 = color2.getColorComponents(new float[3]);
      float red = rgb1[0] * r + rgb2[0] * ir;
      float green = rgb1[1] * r + rgb2[1] * ir;
      float blue = rgb1[2] * r + rgb2[2] * ir;
      if (red < 0.0F) {
         red = 0.0F;
      } else if (red > 255.0F) {
         red = 255.0F;
      }

      if (green < 0.0F) {
         green = 0.0F;
      } else if (green > 255.0F) {
         green = 255.0F;
      }

      if (blue < 0.0F) {
         blue = 0.0F;
      } else if (blue > 255.0F) {
         blue = 255.0F;
      }

      Color color3 = null;

      try {
         color3 = new Color(red, green, blue);
      } catch (IllegalArgumentException var13) {
      }

      return color3;
   }

   public static Color blendMultiple(double offset, Color... colors) {
      Color color11 = colors[0];
      Color color22 = colors[1];
      if (offset > 1.0) {
         double left = offset % 1.0;
         int off = (int)offset;
         offset = off % 2 == 0 ? left : 1.0 - left;
      }

      offset *= colors.length - 1;

      for (int i = colors.length - 2; i > -1; i--) {
         if (offset >= i) {
            offset -= i;
            color11 = colors[i];
            color22 = colors[i + 1];
            break;
         }
      }

      double inversePercent = 1.0 - offset;
      int redPart = (int)(color11.getRed() * inversePercent + color22.getRed() * offset);
      int greenPart = (int)(color11.getGreen() * inversePercent + color22.getGreen() * offset);
      int bluePart = (int)(color11.getBlue() * inversePercent + color22.getBlue() * offset);
      int alphaPart = (int)(color11.getAlpha() * inversePercent + color22.getAlpha() * offset);
      return new Color(Math.max(Math.min(redPart, 255), 0), Math.max(Math.min(greenPart, 255), 0), Math.max(Math.min(bluePart, 255), 0), alphaPart);
   }

   public static int getAstolfo(float counter, int alpha, float speed) {
      int width = 110;
      double rainbowState = Math.ceil(System.currentTimeMillis() - (long)counter * 110L) / speed;
      rainbowState %= 360.0;
      float hue = (float)(rainbowState / 360.0) < 0.5 ? -((float)(rainbowState / 360.0)) : (float)(rainbowState / 360.0);
      double v1 = Math.ceil((float)System.currentTimeMillis() + counter * 109.0F) / 5.0;
      double var12;
      float[] colors = getHSB(
         Color.getHSBColor((float)((var12 = v1 % 360.0) / 360.0) < 0.5 ? -((float)(var12 / 360.0)) : (float)(var12 / 360.0), 0.5F, 1.0F).getRGB()
      );
      Color color = Color.getHSBColor(hue, colors[1], colors[2]);
      return new Color(color.getRed(), color.getGreen(), color.getBlue(), alpha).getRGB();
   }

   private static float[] getHSB(int value) {
      float[] hsbValues = new float[3];
      int cMax = Math.max(value >>> 16 & 0xFF, value >>> 8 & 0xFF);
      if ((value & 0xFF) > cMax) {
         cMax = value & 0xFF;
      }

      int cMin = Math.min(value >>> 16 & 0xFF, value >>> 8 & 0xFF);
      if ((value & 0xFF) < cMin) {
         cMin = value & 0xFF;
      }

      float brightness = cMax / 255.0F;
      float saturation = cMax != 0 ? (float)(cMax - cMin) / cMax : 0.0F;
      float hue;
      if (saturation == 0.0F) {
         hue = 0.0F;
      } else {
         float redC = (float)(cMax - (value >>> 16 & 0xFF)) / (cMax - cMin);
         float greenC = (float)(cMax - (value >>> 8 & 0xFF)) / (cMax - cMin);
         float blueC = (float)(cMax - (value & 0xFF)) / (cMax - cMin);
         hue = ((value >>> 16 & 0xFF) == cMax ? blueC - greenC : ((value >>> 8 & 0xFF) == cMax ? 2.0F + redC - blueC : 4.0F + greenC - redC)) / 6.0F;
         if (hue < 0.0F) {
            hue++;
         }
      }

      hsbValues[0] = hue;
      hsbValues[1] = saturation;
      hsbValues[2] = brightness;
      return hsbValues;
   }
}
