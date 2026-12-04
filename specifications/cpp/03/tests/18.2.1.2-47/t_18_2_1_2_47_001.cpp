#include <cassert>
#include <limits>

int main() {
    double n = std::numeric_limits<double>::signaling_NaN();
    assert(!(n == n));
    return 0;
}
