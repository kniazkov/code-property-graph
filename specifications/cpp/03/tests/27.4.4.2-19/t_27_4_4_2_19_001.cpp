#include <sstream>

int main() {
    std::ostringstream a;
    std::ostringstream b;
    std::ios_base& r = b.copyfmt(a);
    return (&r == static_cast<std::ios_base*>(&b)) ? 0 : 1;
}
