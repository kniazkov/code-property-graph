#include <sstream>

int main() {
    std::ostringstream a;
    std::ostringstream b;
    a.iword(0) = 9;
    b.copyfmt(a);
    return (b.iword(0) == 9) ? 0 : 1;
}
