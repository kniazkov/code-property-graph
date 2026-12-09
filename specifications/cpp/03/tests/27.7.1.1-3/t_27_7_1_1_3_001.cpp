#include <sstream>

int main() {
    std::stringbuf buf("abc");
    return (buf.str() == "abc") ? 0 : 1;
}
