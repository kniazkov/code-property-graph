#define STR(x) #x
#define WIDTH 16
#if WIDTH == 16
int ok() { log("tile:" STR(16)); return WIDTH; }
#else
#error wrong
#endif
