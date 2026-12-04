#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<double>::has_signaling_NaN);
    return 0;
}
