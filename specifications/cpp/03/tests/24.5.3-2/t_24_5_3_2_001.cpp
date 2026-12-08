#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("z");
    std::istreambuf_iterator<char> it(is);
    char c = *it;
    assert(c == 'z');
    return 0;
}
