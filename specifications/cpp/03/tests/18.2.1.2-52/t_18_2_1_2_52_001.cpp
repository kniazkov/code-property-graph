#include <cassert>
#include <limits>

int main() {
    assert(!std::numeric_limits<int>::is_iec559);
    return 0;
}
