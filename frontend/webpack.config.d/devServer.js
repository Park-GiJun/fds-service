if (config.devServer) {
    config.devServer.port = 19330;
    config.devServer.historyApiFallback = true;
    config.devServer.proxy = [{
        context: ['/api/sim'],
        target: process.env.TRAFFIC_BOT_URL || 'http://localhost:19322',
        changeOrigin: true,
    }];
}
