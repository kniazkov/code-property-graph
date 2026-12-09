#include <sstream>

int main() {
    std::stringbuf buf;
    std::streambuf* r = buf.pubsetbuf(0, 0);
    return (r == &buf) ? 0 : 1;
}
