#include <cassert>
#include <sstream>

int main() {
    std::istringstream in("3.5");
    double v = 0;
    in >> v;
    assert(v == 3.5);
    return 0;
}
