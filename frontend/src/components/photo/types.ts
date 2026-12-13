/** A recipe's photo (008 contracts/photos-api.md `RecipePhoto`); null when it has none. */
export interface RecipePhoto {
  /** About 400 px wide: for cards. */
  thumbnailUrl: string;
  /** At most 1600 px on the longest side: for recipe details and the public view. */
  displayUrl: string;
  /** Pixel size of the display version. */
  width: number;
  height: number;
}
