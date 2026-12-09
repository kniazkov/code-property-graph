#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    return (os.width() == 0) ? 0 : 1;
}
