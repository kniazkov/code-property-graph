#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<double>::min_exponent10 < 0);
    return 0;
}
