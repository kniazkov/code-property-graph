#include <iostream>
#include <sstream>

int main() {
    std::ostringstream os;
    std::ostream* old = os.tie();
    std::ostream* ret = os.tie(&std::cout);
    return (ret == old) ? 0 : 1;
}
