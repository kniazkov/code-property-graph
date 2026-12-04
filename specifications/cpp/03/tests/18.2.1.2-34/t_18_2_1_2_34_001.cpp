#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<double>::has_quiet_NaN);
    return 0;
}
