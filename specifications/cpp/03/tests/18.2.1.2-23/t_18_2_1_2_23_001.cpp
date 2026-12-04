#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<double>::min_exponent < 0);
    return 0;
}
