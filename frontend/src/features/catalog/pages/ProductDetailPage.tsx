import { useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { Price } from '../../../components/common/Price';
import { EmptyState, ErrorState } from '../../../components/common/States';
import { StoreFooter } from '../../../components/layout/StoreFooter';
import { StoreHeader } from '../../../components/layout/StoreHeader';
import { Alert } from '../../../components/ui/Alert';
import { messageForProblem, problemFromError } from '../../../lib/errors';
import { useAuth } from '../../auth/session/authContext';
import { loginPathWithReturnTo } from '../../auth/returnTo';
import { useAddCartItem } from '../../cart/hooks/useCart';
import { useProduct } from '../hooks/useCatalog';
import type {
  ProductColorOption,
  ProductDetailResponse,
  ProductImageResponse,
} from '../model/types';

function galleryFor(
  color: ProductColorOption | null,
  product: ProductDetailResponse,
): ProductImageResponse[] {
  const images = product.images;
  if (color) {
    const ids = new Set(color.galleryImageIds);
    const colourImages = images.filter((image) => ids.has(image.id));
    if (colourImages.length > 0) {
      return colourImages;
    }
  }
  const shared = images.filter((image) => image.productColorId === null);
  if (shared.length > 0) {
    return shared;
  }
  const primary = images.find((image) => image.isPrimary);
  if (primary) {
    return [primary, ...images.filter((image) => image.id !== primary.id)];
  }
  return images;
}

function DetailSkeleton() {
  return (
    <div role="status" aria-live="polite" className="grid gap-8 md:grid-cols-2">
      <span className="sr-only">Loading piece…</span>
      <div
        aria-hidden="true"
        className="aspect-[4/5] animate-pulse rounded-soft bg-white/80"
      />
      <div aria-hidden="true" className="flex flex-col gap-4">
        <div className="h-4 w-24 animate-pulse rounded-pill bg-white/80" />
        <div className="h-10 w-2/3 animate-pulse rounded-soft bg-white/80" />
        <div className="h-5 w-32 animate-pulse rounded-pill bg-white/80" />
        <div className="h-20 w-full animate-pulse rounded-soft bg-white/80" />
      </div>
    </div>
  );
}

export function ProductDetailPage() {
  const { slug } = useParams<{ slug: string }>();
  const product = useProduct(slug);

  const problem = problemFromError(product.error);
  const notFound =
    problem?.code === 'PRODUCT_NOT_FOUND' || problem?.status === 404;

  return (
    <div className="flex min-h-dvh flex-col bg-offwhite text-ink">
      <a
        href="#store-main"
        className="sr-only rounded-soft bg-ink px-4 py-2 text-white focus:not-sr-only focus:absolute focus:top-3 focus:left-3 focus:z-50"
      >
        Skip to content
      </a>
      <StoreHeader />

      <main
        id="store-main"
        className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-6 px-5 py-8 sm:px-8 sm:py-10"
      >
        {product.isPending ? (
          <DetailSkeleton />
        ) : notFound ? (
          <EmptyState
            title="This piece isn’t available"
            action={
              <Link
                to="/shop"
                className="inline-flex min-h-touch items-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white"
              >
                Browse the shop
              </Link>
            }
          >
            It may be a draft, archived, or the link may be out of date.
          </EmptyState>
        ) : product.isError || !product.data ? (
          <ErrorState
            title="We couldn’t load this piece."
            onRetry={() => void product.refetch()}
            retrying={product.isFetching}
          />
        ) : (
          <ProductDetail product={product.data} />
        )}
      </main>

      <StoreFooter />
    </div>
  );
}

function ProductDetail({ product }: { product: ProductDetailResponse }) {
  const { status } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const addItem = useAddCartItem();
  const [selectedColorId, setSelectedColorId] = useState<number | null>(null);
  const [selectedSizeId, setSelectedSizeId] = useState<number | null>(null);
  const [activeImageId, setActiveImageId] = useState<number | null>(null);
  const [addedMessage, setAddedMessage] = useState<string | null>(null);
  const [addError, setAddError] = useState<string | null>(null);

  const colors = product.colors;
  const selectedColor =
    colors.find((color) => color.productColorId === selectedColorId) ??
    colors[0] ??
    null;
  const sizes = selectedColor?.sizes ?? [];
  const selectedSize =
    sizes.find((size) => size.sizeId === selectedSizeId) ?? null;
  const gallery = galleryFor(selectedColor, product);
  const activeImage =
    gallery.find((image) => image.id === activeImageId) ?? gallery[0] ?? null;
  const price = selectedSize ? selectedSize.price : product.basePrice;

  const chooseColor = (color: ProductColorOption) => {
    setSelectedColorId(color.productColorId);
    setSelectedSizeId(null);
    setActiveImageId(null);
    setAddedMessage(null);
    setAddError(null);
  };

  const chooseSize = (sizeId: number) => {
    setSelectedSizeId(sizeId);
    setAddedMessage(null);
    setAddError(null);
  };

  let availability: string | null = null;
  if (selectedSize) {
    if (!selectedSize.inStock) {
      availability = 'Out of stock';
    } else if (selectedSize.lowStock) {
      availability = `Only ${selectedSize.availableQuantity} left in stock`;
    } else {
      availability = 'In stock';
    }
  }

  const canAdd = selectedSize !== null && selectedSize.inStock;
  const addNote = !selectedSize
    ? 'Select a colour and size to add this piece to your bag.'
    : !selectedSize.inStock
      ? 'This size is out of stock.'
      : 'Prices and stock are confirmed by the store when you add to your bag.';

  const onAddToBag = () => {
    if (!selectedSize || !selectedSize.inStock || addItem.isPending) {
      return;
    }
    setAddedMessage(null);
    setAddError(null);
    if (status !== 'authenticated') {
      navigate(loginPathWithReturnTo(`${location.pathname}${location.search}`));
      return;
    }
    addItem.mutate(
      { variantId: selectedSize.variantId, quantity: 1 },
      {
        onSuccess: (cart) => {
          setAddedMessage(
            `${product.name} (${selectedColor?.name ?? 'Default'} / ${selectedSize.label}) was added to your bag. Bag now has ${cart.totalQuantity} ${
              cart.totalQuantity === 1 ? 'item' : 'items'
            }.`,
          );
        },
        onError: (error) => {
          setAddError(
            messageForProblem(
              problemFromError(error),
              'We could not add this piece to your bag. Please try again.',
            ),
          );
        },
      },
    );
  };

  return (
    <div className="flex flex-col gap-5">
      <nav aria-label="Breadcrumb">
        <ol className="flex flex-wrap items-center gap-1 text-sm text-ink-muted">
          <li>
            <Link
              to="/"
              className="inline-flex min-h-touch items-center rounded-pill pr-1 hover:text-ink"
            >
              Home
            </Link>
          </li>
          <li className="flex items-center gap-1">
            <span aria-hidden="true">/</span>
            <Link
              to={`/category/${product.category.slug}`}
              className="inline-flex min-h-touch items-center rounded-pill px-1 hover:text-ink"
            >
              {product.category.name}
            </Link>
          </li>
          <li className="flex items-center gap-1">
            <span aria-hidden="true">/</span>
            <span aria-current="page" className="px-1 text-ink">
              {product.name}
            </span>
          </li>
        </ol>
      </nav>

      <div className="grid gap-8 md:grid-cols-2 md:gap-10">
        <section aria-label="Product images" className="flex flex-col gap-3">
          <div className="overflow-hidden rounded-soft border border-line bg-white/80">
            {activeImage ? (
              <img
                src={activeImage.url}
                alt={activeImage.altText}
                className="aspect-[4/5] size-full object-cover"
              />
            ) : (
              <div
                aria-label="No image available"
                role="img"
                className="flex aspect-[4/5] items-center justify-center bg-lilac/40 font-display text-4xl text-ink/50"
              >
                {product.name.slice(0, 1)}
              </div>
            )}
          </div>
          {gallery.length > 1 ? (
            <ul
              aria-label="Gallery thumbnails"
              className="flex flex-wrap gap-2"
            >
              {gallery.map((image, index) => {
                const selected = activeImage?.id === image.id;
                return (
                  <li key={image.id}>
                    <button
                      type="button"
                      aria-label={`View image ${index + 1}: ${image.altText}`}
                      aria-pressed={selected}
                      onClick={() => setActiveImageId(image.id)}
                      className={`block size-20 overflow-hidden rounded-soft border-2 bg-white transition-colors ${
                        selected
                          ? 'border-ink'
                          : 'border-line hover:border-ink/50'
                      }`}
                    >
                      <img
                        src={image.url}
                        alt=""
                        className="size-full object-cover"
                      />
                    </button>
                  </li>
                );
              })}
            </ul>
          ) : null}
        </section>

        <section
          aria-labelledby="product-title"
          className="flex flex-col gap-5"
        >
          <div>
            <Link
              to={`/category/${product.category.slug}`}
              className="inline-flex min-h-touch items-center text-sm font-medium text-ink-muted underline decoration-line underline-offset-4 hover:text-ink"
            >
              {product.category.name}
            </Link>
            <h1
              id="product-title"
              className="mt-1 font-display text-4xl font-medium tracking-tight sm:text-5xl"
            >
              {product.name}
            </h1>
            {product.shortDescription ? (
              <p className="mt-3 text-base leading-relaxed text-ink-muted">
                {product.shortDescription}
              </p>
            ) : null}
          </div>

          <div className="flex flex-wrap items-baseline gap-3">
            <Price
              amount={price}
              currency={product.currency}
              className="font-display text-3xl font-medium tracking-tight"
            />
            {selectedSize ? (
              <span className="text-sm text-ink-muted">
                Size {selectedSize.label}
              </span>
            ) : null}
          </div>

          {colors.length > 0 ? (
            <fieldset className="flex flex-col gap-2">
              <legend className="text-sm font-medium text-ink">
                Colour
                {selectedColor ? (
                  <span className="font-normal text-ink-muted">
                    {' '}
                    — {selectedColor.name}
                  </span>
                ) : null}
              </legend>
              <div className="flex flex-wrap gap-2">
                {colors.map((color) => {
                  const selected =
                    selectedColor?.productColorId === color.productColorId;
                  return (
                    <button
                      key={color.productColorId}
                      type="button"
                      aria-pressed={selected}
                      onClick={() => chooseColor(color)}
                      className={`inline-flex min-h-touch items-center gap-2 rounded-pill border px-4 text-sm font-medium transition-colors ${
                        selected
                          ? 'border-ink bg-ink text-white'
                          : 'border-line bg-white text-ink hover:bg-offwhite'
                      }`}
                    >
                      <span
                        aria-hidden="true"
                        className="size-4 rounded-full border border-ink/15"
                        style={{ backgroundColor: color.hexCode }}
                      />
                      {color.name}
                    </button>
                  );
                })}
              </div>
            </fieldset>
          ) : null}

          <fieldset className="flex flex-col gap-2">
            <legend className="text-sm font-medium text-ink">Size</legend>
            {sizes.length > 0 ? (
              <div className="flex flex-wrap gap-2">
                {sizes.map((size) => {
                  const selected = selectedSize?.sizeId === size.sizeId;
                  return (
                    <button
                      key={size.sizeId}
                      type="button"
                      disabled={!size.inStock}
                      aria-pressed={selected}
                      onClick={() => chooseSize(size.sizeId)}
                      className={`inline-flex min-h-touch min-w-touch items-center justify-center rounded-pill border px-4 text-sm font-medium transition-colors disabled:cursor-not-allowed disabled:border-line disabled:bg-offwhite disabled:text-ink-subtle ${
                        selected
                          ? 'border-ink bg-ink text-white'
                          : 'border-line bg-white text-ink hover:bg-offwhite'
                      }`}
                    >
                      {size.label}
                    </button>
                  );
                })}
              </div>
            ) : (
              <p className="text-sm text-ink-muted">
                No sizes are available for this colour right now.
              </p>
            )}
            {selectedSize && !selectedSize.inStock ? (
              <p className="text-sm text-ink-muted">
                This size is currently out of stock.
              </p>
            ) : null}
          </fieldset>

          <div className="flex flex-col gap-2" aria-live="polite">
            {availability ? (
              <p
                className={`text-sm font-medium ${
                  availability === 'Out of stock'
                    ? 'text-ink-muted'
                    : availability.startsWith('Only')
                      ? 'text-ink'
                      : 'text-ink-muted'
                }`}
              >
                {availability}
              </p>
            ) : (
              <p className="text-sm text-ink-muted">
                Select a size to see availability.
              </p>
            )}
          </div>

          <div className="sticky bottom-4 z-10 flex flex-col gap-2 rounded-soft border border-line bg-white/95 p-4 shadow-sm md:static md:bg-transparent md:p-0 md:shadow-none">
            <button
              type="button"
              onClick={onAddToBag}
              disabled={!canAdd || addItem.isPending}
              aria-describedby="add-to-bag-note"
              className="inline-flex min-h-touch w-full items-center justify-center rounded-pill border border-ink bg-ink px-6 text-base font-medium text-white disabled:cursor-not-allowed disabled:opacity-60 md:w-auto"
            >
              {addItem.isPending ? 'Adding to bag…' : 'Add to bag'}
            </button>
            <p
              id="add-to-bag-note"
              className="text-xs leading-relaxed text-ink-muted"
            >
              {addNote}
            </p>
            {addedMessage ? (
              <Alert tone="success">
                {addedMessage}{' '}
                <Link
                  to="/cart"
                  className="font-medium underline underline-offset-4"
                >
                  View bag
                </Link>
              </Alert>
            ) : null}
            {addError ? <Alert tone="error">{addError}</Alert> : null}
          </div>

          <div className="border-t border-line pt-5">
            <h2 className="font-display text-xl font-medium">Details</h2>
            <p className="mt-2 text-sm leading-relaxed whitespace-pre-line text-ink-muted">
              {product.description}
            </p>
          </div>
        </section>
      </div>
    </div>
  );
}

export default ProductDetailPage;
