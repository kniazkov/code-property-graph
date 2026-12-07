#include <cassert>
#include <sstream>

int main() {
    std::istringstream in("1e3");
    double v = 0;
    in >> v;
    assert(v == 1000.0);
    return 0;
}
