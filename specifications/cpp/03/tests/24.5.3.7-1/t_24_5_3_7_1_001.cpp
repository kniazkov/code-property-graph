#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("z");
    std::istreambuf_iterator<char> a(is);
    std::istreambuf_iterator<char> e;
    assert(a != e);
    return 0;
}
