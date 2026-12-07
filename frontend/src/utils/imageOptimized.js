import { imageVariants } from './imageVariants';

/**
 * 将本地图片转换为 WebP 的 src / srcSet；外部链接原样返回。
 * @param {string} src 图片地址
 * @param {string} sizes 响应式尺寸描述
 */
export const getOptimizedImage = (src, sizes) => {
  if (!src) return { src };

  const widths = imageVariants[src];
  if (!widths || widths.length === 0) return { src };

  const base = src.replace(/\.[^./]+$/, '');
  const largest = widths[widths.length - 1];

  return {
    src: `${base}-${largest}.webp`,
    srcSet: widths.map((w) => `${base}-${w}.webp ${w}w`).join(', '),
    sizes,
  };
};
