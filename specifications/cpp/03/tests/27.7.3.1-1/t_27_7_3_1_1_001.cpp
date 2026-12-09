#include <sstream>

int main() {
    std::ostringstream os;
    return (os.str() == "") ? 0 : 1;
}
