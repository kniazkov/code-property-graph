#include <sstream>

int main() {
    std::stringbuf buf("abc");
    return (buf.in_avail() == 3) ? 0 : 1;
}
