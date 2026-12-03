#include <cassert>

struct process { static process* running; };
process* process::running = 0;

int main() {
    assert(process::running == 0);
    return 0;
}
