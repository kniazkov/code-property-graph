#include <cassert>
#include <sstream>

int main() {
    std::istringstream in("5");
    int v = 0;
    in >> v;
    assert(v == 5);
    assert(in.eof());
    return 0;
}
