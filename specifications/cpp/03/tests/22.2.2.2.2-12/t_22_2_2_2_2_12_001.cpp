#include <cassert>
#include <sstream>

int main() {
    int x = 0;
    std::ostringstream out;
    out << (void*)&x;
    assert(!out.str().empty());
    return 0;
}
