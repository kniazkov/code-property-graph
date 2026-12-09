#include <iostream>
#include <sstream>

int main() {
    std::ostringstream os;
    os.tie(&std::cout);
    return (os.tie() == &std::cout) ? 0 : 1;
}
