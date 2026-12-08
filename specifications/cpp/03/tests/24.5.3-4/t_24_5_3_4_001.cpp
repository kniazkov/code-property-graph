#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istreambuf_iterator<char> e1;
    std::istreambuf_iterator<char> e2;
    assert(e1 == e2);
    std::istringstream is("x");
    std::istreambuf_iterator<char> it(is);
    assert(!(it == e1));
    return 0;
}
