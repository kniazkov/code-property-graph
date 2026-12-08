#include <cassert>
#include <iterator>
#include <sstream>
#include <string>

int main() {
    std::ostringstream os;
    std::ostream_iterator<int> it(os, " ");
    *it = 1;
    *it = 2;
    assert(os.str() == "1 2 ");
    return 0;
}
