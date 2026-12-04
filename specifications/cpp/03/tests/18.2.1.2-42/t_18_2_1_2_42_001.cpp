#include <cassert>
#include <limits>

int main() {
    assert(!std::numeric_limits<int>::has_denorm_loss);
    return 0;
}
