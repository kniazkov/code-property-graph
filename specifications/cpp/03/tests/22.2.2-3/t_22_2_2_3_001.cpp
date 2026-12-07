#include <cassert>
#include <sstream>

int main() {
    std::istringstream in("42");
    int v = 0;
    in >> v;
    assert(v == 42);
    return 0;
}
