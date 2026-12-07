#include <cassert>
#include <sstream>

int main() {
    std::istringstream in("123456789");
    long v = 0;
    in >> v;
    assert(v == 123456789L);
    return 0;
}
