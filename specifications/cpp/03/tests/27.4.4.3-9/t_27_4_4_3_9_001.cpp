#include <sstream>

int main() {
    std::ostringstream a;
    std::ostringstream b;
    std::ostringstream c;
    b.setstate(std::ios_base::failbit);
    c.setstate(std::ios_base::badbit);
    return (!a.fail() && b.fail() && c.fail()) ? 0 : 1;
}
