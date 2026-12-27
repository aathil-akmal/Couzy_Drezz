import { Link } from 'react-router-dom';
import type { ProductCardResponse } from '../../features/catalog/model/types';
import { Price } from './Price';

interface ProductCardProps {
  product: ProductCardResponse;
}

/**
 * Storefront product card: 4:5 imagery, hover image change, price,
 * colour swatches and availability badge.
 */
export function ProductCard({ product }: ProductCardProps) {
  const hasHover =
    product.hoverImage !== null && product.hoverImage !== product.primaryImage;
  const priceFromDiffers =
    product.priceFrom !== product.basePrice &&
    product.colors.length > 0 &&
    product.priceFrom !== '';

  return (
    <article className="group flex h-full flex-col overflow-hidden rounded-soft border border-line bg-white/90 shadow-sm transition-shadow hover:shadow-md">
      <Link
        to={`/product/${product.slug}`}
        className="relative block aspect-[4/5] overflow-hidden bg-offwhite"
        aria-label={product.name}
      >
        {product.primaryImage ? (
          <img
            src={product.primaryImage}
            alt={product.primaryImageAlt ?? product.name}
            loading="lazy"
            className="size-full object-cover transition-opacity duration-300 group-hover:opacity-0"
          />
        ) : (
          <span
            aria-hidden="true"
            className="flex size-full items-center justify-center bg-lilac/50 font-display text-3xl text-ink/60"
          >
            {product.name.slice(0, 1)}
          </span>
        )}
        {hasHover ? (
          <img
            src={product.hoverImage ?? undefined}
            alt={product.hoverImageAlt ?? `${product.name} alternate view`}
            loading="lazy"
            className="absolute inset-0 size-full object-cover opacity-0 transition-opacity duration-300 group-hover:opacity-100"
          />
        ) : null}
        <span
          className={`absolute top-3 left-3 rounded-pill px-2.5 py-1 text-xs font-medium ${
            product.inStock ? 'bg-white/90 text-ink' : 'bg-ink/85 text-white'
          }`}
        >
          {product.inStock ? 'In stock' : 'Out of stock'}
        </span>
      </Link>

      <div className="flex flex-1 flex-col gap-2 p-4">
        <h3 className="font-display text-lg leading-snug font-medium">
          <Link
            to={`/product/${product.slug}`}
            className="rounded-sm hover:text-ink-muted"
          >
            {product.name}
          </Link>
        </h3>

        <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
          <Price
            amount={product.priceFrom}
            currency={product.currency}
            prefix={priceFromDiffers ? 'From' : undefined}
            className="text-sm font-medium text-ink"
          />
          {product.reviewCount > 0 ? (
            <span className="text-xs text-ink-muted">
              {product.ratingAverage.toFixed(1)} ★ ({product.reviewCount})
            </span>
          ) : null}
        </div>

        {product.colors.length > 0 ? (
          <ul
            className="mt-auto flex flex-wrap items-center gap-1.5 pt-1"
            aria-label={`Colours for ${product.name}`}
          >
            {product.colors.map((color) => (
              <li key={color.colorId}>
                <span
                  title={color.name}
                  aria-label={color.name}
                  role="img"
                  className="block size-4 rounded-full border border-ink/15"
                  style={{ backgroundColor: color.hexCode }}
                />
              </li>
            ))}
          </ul>
        ) : null}
      </div>
    </article>
  );
}
