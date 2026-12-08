#include <cassert>
#include <bitset>
#include <stdexcept>

int main() {
    std::bitset<64> b;
    b.set(40);
    bool thrown = false;
    try { b.to_ulong(); } catch (const std::overflow_error&) { thrown = true; }
    assert(thrown);
    return 0;
}
