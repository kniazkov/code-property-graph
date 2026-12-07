#include <cassert>
#include <sstream>

int main() {
    std::istringstream in("88");
    int v = 0;
    in >> v;
    assert(v == 88);
    assert(in.good() || in.eof());
    return 0;
}
