#include <cassert>
#include <sstream>

int main() {
    std::istringstream in("2.5");
    double v = 0;
    in >> v;
    assert(v == 2.5);
    return 0;
}
