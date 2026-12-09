#include <sstream>

int main() {
    std::wstringstream ws;
    std::wstringbuf* b = ws.rdbuf();
    (void)b;
    return 0;
}
