#include <cassert>
#include <bitset>

int main() {
    const std::bitset<4> a;
    assert(!a[0]);
    return 0;
}
