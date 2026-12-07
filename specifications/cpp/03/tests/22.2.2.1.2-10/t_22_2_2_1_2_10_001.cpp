#include <cassert>
#include <sstream>

int main() {
    std::istringstream in("45x");
    int v = 0;
    in >> v;
    assert(v == 45);
    assert(in.peek() == 'x');
    return 0;
}
