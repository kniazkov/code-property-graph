#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("mn");
    std::istreambuf_iterator<char> it(is);
    char c = *it++;
    assert(c == 'm');
    assert(*it == 'n');
    return 0;
}
