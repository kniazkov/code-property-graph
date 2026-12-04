#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<double>::min() > 0.0);
    return 0;
}
