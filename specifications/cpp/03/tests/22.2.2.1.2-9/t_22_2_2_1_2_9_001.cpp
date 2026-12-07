#include <cassert>
#include <sstream>

int main() {
    std::istringstream in("12,5");
    double v = 0;
    in >> v;
    assert(v == 12.0);
    return 0;
}
