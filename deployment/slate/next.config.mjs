const appSailOrigin = "https://invictus-50048838148.development.catalystappsail.in";

export default {
  poweredByHeader: false,
  async rewrites() {
    return {
      beforeFiles: [{ source: "/:path*", destination: `${appSailOrigin}/:path*` }],
    };
  },
};
