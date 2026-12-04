#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<double>::round_error() >= 0.0);
    return 0;
}
