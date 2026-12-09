#include <sstream>

int main() {
    std::stringbuf buf;
    buf.sputc('x');
    return (buf.str() == "x") ? 0 : 1;
}
