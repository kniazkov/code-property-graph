#include <sstream>

int main() {
    std::stringstream ss;
    return (ss.str() == "") ? 0 : 1;
}
