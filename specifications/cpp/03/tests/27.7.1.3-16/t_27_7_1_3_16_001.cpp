#include <sstream>

int main() {
    std::stringbuf buf("abc");
    buf.pubsetbuf(0, 0);
    return (buf.str() == "abc") ? 0 : 1;
}
